package app.swipeclean

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as Settings_
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import app.swipeclean.core.data.Settings
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.PhotoAccess
import app.swipeclean.core.media.SortOrder
import app.swipeclean.core.media.byPerson
import app.swipeclean.feature.albums.AlbumGrid
import app.swipeclean.feature.bin.BinScreen
import app.swipeclean.feature.grid.GridScreen
import app.swipeclean.feature.people.AlbumPicker
import app.swipeclean.feature.people.NamingScreen
import app.swipeclean.feature.people.PeopleScreen
import app.swipeclean.feature.people.PeopleViewModel
import app.swipeclean.feature.people.PersonPicker
import app.swipeclean.feature.people.PersonScreen
import app.swipeclean.feature.people.TagDialog
import app.swipeclean.feature.people.label
import app.swipeclean.feature.people.ordered
import app.swipeclean.feature.permission.PermissionScreen
import app.swipeclean.feature.permission.SelectedOnlyNotice
import app.swipeclean.feature.search.IndexSection
import app.swipeclean.feature.search.IndexViewModel
import app.swipeclean.feature.search.SearchBar
import app.swipeclean.feature.search.SearchScreen
import app.swipeclean.feature.search.SearchViewModel
import app.swipeclean.feature.settings.SettingsScreen
import app.swipeclean.feature.similar.SimilarScreen
import app.swipeclean.feature.viewer.ViewerScreen
import app.swipeclean.ui.component.BusyOverlay
import app.swipeclean.ui.component.Choice
import app.swipeclean.ui.component.MenuAction
import app.swipeclean.ui.component.Message
import app.swipeclean.ui.component.TopBar
import app.swipeclean.ui.component.UndoBar
import app.swipeclean.ui.component.share
import app.swipeclean.ui.theme.Theme
import com.composables.icons.lucide.CircleUser
import com.composables.icons.lucide.Images
import com.composables.icons.lucide.Layers
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.UserMinus
import com.composables.icons.lucide.Users
import kotlinx.serialization.Serializable

@Serializable
data object AlbumsKey : NavKey

@Serializable
data class GridKey(val bucketId: Long) : NavKey

@Serializable
data object BinKey : NavKey

@Serializable
data object PeopleKey : NavKey

@Serializable
data class PersonKey(val personId: Long) : NavKey

@Serializable
data object NamingKey : NavKey

/** The viewer, going through one person's photos. */
@Serializable
data class PersonViewerKey(val personId: Long, val photoId: Long) : NavKey

@Serializable
data object SettingsKey : NavKey

/** [bucketId] is null for the whole library. */
@Serializable
data class SimilarKey(val bucketId: Long?) : NavKey

@Serializable
data object SearchKey : NavKey

@Serializable
data class SearchViewerKey(val photoId: Long) : NavKey

@Serializable
data class ViewerKey(val bucketId: Long, val photoId: Long) : NavKey

@Composable
fun AppRoot(model: LibraryViewModel, settings: Settings) {
    val access by model.photoAccess.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(Theme.colors.background).safeDrawingPadding()) {
        if (access == PhotoAccess.None) {
            PermissionScreen(onChanged = model::refreshAccess)
        } else {
            Screens(model, settings, access)
        }
    }
}

@Composable
private fun Screens(model: LibraryViewModel, settings: Settings, access: PhotoAccess) {
    val library by model.library.collectAsStateWithLifecycle()
    val backStack = rememberNavBackStack(AlbumsKey)
    val faces: PeopleViewModel = viewModel()
    // Made here so that new photos are indexed whenever the app opens.
    val index: IndexViewModel = viewModel()
    val search: SearchViewModel = viewModel()
    // The photos being tagged, while the sheet for that is open.
    var tagging by rememberSaveable { mutableStateOf<LongArray?>(null) }
    fun tag(photos: List<MediaItem>) {
        tagging = photos.map { it.id }.toLongArray()
    }
    /** The names of the people in each photo. */
    @Composable
    fun namesByPhoto(): Map<Long, String> {
        val people by faces.people.collectAsStateWithLifecycle()
        return remember(people) {
            val names = HashMap<Long, MutableList<String>>()
            people?.forEach { person ->
                val name = person.person.name ?: return@forEach
                person.photos.forEach { names.getOrPut(it.id) { mutableListOf() } += name }
            }
            names.mapValues { (_, list) -> list.sortedBy { it.lowercase() }.joinToString() }
        }
    }
    @Composable
    fun namesOf(): (MediaItem) -> String {
        val names = namesByPhoto()
        return { names[it.id].orEmpty() }
    }
    /** An album in the order shown, which the viewer follows too. */
    @Composable
    fun inOrder(album: List<MediaItem>, names: Map<Long, String>): List<MediaItem> =
        if (settings.sort != SortOrder.Person) album else remember(album, names) { album.byPerson(names) }
    LaunchedEffect(library.items) {
        faces.show(library.items)
        search.show(library.items)
    }
    // Asked when a scan starts, for its progress notification. The scan runs either way.
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    // Moving photos without a dialog also needs this. It is part of photo access, so Android
    // grants it without showing anything to someone who has already allowed all photos.
    val silentMoves by model.canManageMedia.collectAsStateWithLifecycle()
    val mediaLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(silentMoves, access) {
        if (silentMoves && access == PhotoAccess.All) mediaLocation.launch(Manifest.permission.ACCESS_MEDIA_LOCATION)
    }
    fun applyChoices() {
        model.moveStagedToTrash()
        model.moveLiked()
    }
    // Leaving someone's page, by any route, means you have seen what was new there. Looking
    // at one of their photos keeps the page open underneath, and its marks with it.
    LaunchedEffect(backStack) {
        var open = emptySet<Long>()
        snapshotFlow { backStack.filterIsInstance<PersonKey>().mapTo(HashSet()) { it.personId } }.collect { now ->
            (open - now).forEach(faces::seen)
            open = now
        }
    }

    fun back() {
        if (backStack.size <= 1) return
        // Leaving an album is the moment to move the binned photos to the system trash.
        if (backStack.last().holdsStagedPhotos) applyChoices()
        backStack.removeAt(backStack.lastIndex)
    }
    /** The bottom bar switches between top-level screens, with albums underneath. */
    fun show(key: NavKey) {
        if (backStack.any { it.holdsStagedPhotos }) applyChoices()
        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
        if (key != AlbumsKey) backStack.add(key)
    }

    // Whatever the user answers in Android's dialog, the real state is read back afterwards.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        model.onRequestResult(it.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(Unit) {
        model.requests.collect { launcher.launch(IntentSenderRequest.Builder(it.intentSender).build()) }
    }

    val removed by faces.justRemoved.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        NavDisplay(
            backStack = backStack,
            onBack = ::back,
            transitionSpec = { quickFade() },
            popTransitionSpec = { quickFade() },
            predictivePopTransitionSpec = { quickFade() },
            entryProvider = entryProvider {
                entry<AlbumsKey> {
                    Column(Modifier.fillMaxSize()) {
                        TopBar("Albums")
                        if (access == PhotoAccess.Selected) SelectedOnlyNotice(model::refreshAccess)
                        SearchBar({
                            search.clear()
                            backStack.add(SearchKey)
                        })
                        if (!library.loading && library.albums.isEmpty()) {
                            Message("No photos yet", "Photos you take or save will show up here as albums.", Modifier.weight(1f))
                        } else {
                            val context = LocalContext.current
                            AlbumGrid(
                                library.albums,
                                columns = settings.albumColumns,
                                onColumns = { columns -> model.update { it.copy(albumColumns = columns) } },
                                onOpen = { backStack.add(GridKey(it.id)) },
                                onFindSimilar = { backStack.add(SimilarKey(it.id)) },
                                onShare = { context.share(library.album(it.id)) },
                                onBin = { model.binNow(library.album(it.id)) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        BottomBar(AlbumsKey, ::show)
                    }
                }
                entry<SettingsKey> {
                    val silent by model.canManageMedia.collectAsStateWithLifecycle()
                    Column(Modifier.fillMaxSize()) {
                        SettingsScreen(
                            settings,
                            silent,
                            model::wouldExpire,
                            onChange = model::update,
                            onResetPeople = faces::reset,
                            modifier = Modifier.weight(1f),
                            search = {
                                val indexing by index.state.collectAsStateWithLifecycle()
                                IndexSection(
                                    indexing,
                                    onStart = {
                                        if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        index.start()
                                    },
                                    onPause = index::pause,
                                )
                            },
                        )
                        BottomBar(SettingsKey, ::show)
                    }
                }
                entry<BinKey> {
                    val photos by model.bin.collectAsStateWithLifecycle()
                    val silent by model.canManageMedia.collectAsStateWithLifecycle()
                    val context = LocalContext.current
                    Column(Modifier.fillMaxSize()) {
                        BinScreen(
                            photos = photos,
                            canManageMedia = silent,
                            partialAccess = access == PhotoAccess.Selected,
                            onMove = model::moveStagedToTrash,
                            onRestore = model::restore,
                            onDelete = model::delete,
                            onAllowSilent = {
                                context.startActivity(
                                    Intent(Settings_.ACTION_REQUEST_MANAGE_MEDIA, Uri.parse("package:${context.packageName}")),
                                )
                            },
                            modifier = Modifier.weight(1f),
                            columns = settings.gridColumns,
                            onColumns = { columns -> model.update { it.copy(gridColumns = columns) } },
                        )
                        BottomBar(BinKey, ::show)
                    }
                }
                entry<PeopleKey> {
                    val people by faces.people.collectAsStateWithLifecycle()
                    val scan by faces.scan.collectAsStateWithLifecycle()
                    val chosen by faces.albums.collectAsStateWithLifecycle()
                    var choosing by rememberSaveable { mutableStateOf(false) }
                    LaunchedEffect(Unit) { faces.resume() }
                    Column(Modifier.fillMaxSize()) {
                        val albums = chosen
                        if (albums != null && (albums.isEmpty() || choosing)) {
                            AlbumPicker(
                                library.albums,
                                albums,
                                onScan = {
                                    if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    faces.scan(it)
                                    choosing = false
                                },
                                modifier = Modifier.weight(1f),
                                onBack = if (albums.isEmpty()) null else ({ choosing = false }),
                            )
                        } else {
                            PeopleScreen(
                                people = people,
                                scan = scan,
                                crop = faces::crop,
                                onOpen = { backStack.add(PersonKey(it.id)) },
                                onNameFaces = { backStack.add(NamingKey) },
                                onRename = faces::rename,
                                onMerge = faces::merge,
                                onHide = faces::setHidden,
                                onBreakUp = faces::breakUp,
                                onFavourite = faces::setFavourite,
                            rescanning = faces.rescanning.collectAsStateWithLifecycle().value,
                            rescanResult = faces.rescanResult.collectAsStateWithLifecycle().value,
                            onRescan = faces::rescanUnnamed,
                                onChooseAlbums = { choosing = true },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        BottomBar(PeopleKey, ::show)
                    }
                }
                entry<SearchKey> {
                    val people by faces.people.collectAsStateWithLifecycle()
                    val results by search.results.collectAsStateWithLifecycle()
                    val indexing by index.state.collectAsStateWithLifecycle()
                    LaunchedEffect(people) { search.showPeople(people) }
                    LaunchedEffect(indexing.looked, indexing.read) { search.load() }
                    SearchScreen(
                        search = search,
                        results = results,
                        people = people.orEmpty(),
                        crop = faces::crop,
                        indexed = indexing.looked,
                        columns = settings.gridColumns,
                        scrollTo = model.lastViewedId,
                        canUndo = model.canUndo,
                        onColumns = { columns -> model.update { it.copy(gridColumns = columns) } },
                        onOpen = { backStack.add(SearchViewerKey(it.id)) },
                        onBin = model::binAll,
                        onUndo = { model.undo() },
                        onLike = model::like,
                        onTag = ::tag,
                        onBack = ::back,
                    )
                }
                entry<SearchViewerKey> { key ->
                    val results by search.results.collectAsStateWithLifecycle()
                    val liked by model.liked.collectAsStateWithLifecycle()
                    if (results.photos.isNotEmpty()) {
                        ViewerScreen(
                            namesOf = namesOf(),
                            onTag = { tag(listOf(it)) },
                            photos = results.photos,
                            startId = key.photoId,
                            canUndo = model.canUndo,
                            onBin = model::bin,
                            liked = liked,
                            onLike = model::toggleLike,
                            onUndo = model::undo,
                            onViewed = { model.lastViewedId = it },
                            onClose = ::back,
                        )
                    }
                }
                entry<NamingKey> {
                    val people by faces.people.collectAsStateWithLifecycle()
                    NamingScreen(
                        people = people.orEmpty(),
                        crop = faces::crop,
                        onRename = faces::rename,
                        onMerge = faces::merge,
                        onNameFaces = faces::nameFaces,
                        onHide = { faces.setHidden(it, true) },
                        onBack = ::back,
                    )
                }
                entry<PersonKey> { key ->
                    val people by faces.people.collectAsStateWithLifecycle()
                    val person = people?.firstOrNull { it.id == key.personId }
                    // Merged away, or every photo binned: there is nothing left to show here.
                    LaunchedEffect(people != null && person == null) {
                        if (people != null && person == null && backStack.lastOrNull() == key) back()
                    }
                    if (person != null) {
                        val sort = settings.personSort
                        val known by model.known.collectAsStateWithLifecycle()
                        val names = namesByPhoto()
                        val ordered = remember(person, sort, known, names) { person.ordered(sort, known, names) }
                        LaunchedEffect(sort, person.photos) { if (sort.needsFeatures) model.analyse(person.photos) }
                        PersonScreen(
                            photos = ordered,
                            sort = sort,
                            onSort = { order -> model.update { it.copy(personSort = order) } },
                            person = person,
                            others = people.orEmpty().filter { it.id != person.id && !it.person.hidden },
                            crop = faces::crop,
                            canUndo = model.canUndo,
                            finding = faces.finding.collectAsStateWithLifecycle().value,
                            onFind = { faces.findAgain(person.id) },
                            onFavourite = { faces.setFavourite(person.id, it) },
                            columns = settings.gridColumns,
                            onColumns = { columns -> model.update { it.copy(gridColumns = columns) } },
                            onOpen = { backStack.add(PersonViewerKey(person.id, it.id)) },
                            onRename = { faces.rename(person.id, it) },
                            onMerge = faces::merge,
                            onMove = faces::move,
                            onUntag = { faces.untag(it, person.id) },
                            onTag = ::tag,
                            onMoveTags = { photos, to -> faces.moveTags(photos, person.id, to) },
                            onRemove = { faces.remove(it, person.id) },
                            onCover = { faces.setCover(person.id, it) },
                            onBin = model::binAll,
                            onUndo = { model.undo() },
                            onBack = ::back,
                            faces = settings.personFaces,
                            onFaces = { shown -> model.update { it.copy(personFaces = shown) } },
                        )
                    }
                }
                entry<PersonViewerKey> { key ->
                    val people by faces.people.collectAsStateWithLifecycle()
                    val liked by model.liked.collectAsStateWithLifecycle()
                    val person = people?.firstOrNull { it.id == key.personId }
                    val known by model.known.collectAsStateWithLifecycle()
                    val names = namesByPhoto()
                    // The order of the grid it was opened from.
                    val photos = remember(person, settings.personSort, known, names) {
                        person?.ordered(settings.personSort, known, names)
                    }
                    // The photo being moved to someone else.
                    var moving by remember { mutableStateOf<MediaItem?>(null) }
                    fun facesIn(photo: MediaItem) = person?.faces.orEmpty().filter { it.mediaId == photo.id }.map { it.id }
                    LaunchedEffect(people != null && photos == null) {
                        if (people != null && photos == null && backStack.lastOrNull() == key) back()
                    }
                    if (person != null && photos != null) {
                        ViewerScreen(
                            namesOf = namesOf(),
                            onTag = { tag(listOf(it)) },
                            photos = photos,
                            startId = key.photoId,
                            canUndo = model.canUndo,
                            onBin = model::bin,
                            liked = liked,
                            onLike = model::toggleLike,
                            onUndo = model::undo,
                            onViewed = { model.lastViewedId = it },
                            onClose = ::back,
                            moreActions = { photo ->
                                val here = facesIn(photo)
                                buildList {
                                    add(MenuAction("Not this person", Lucide.UserMinus) {
                                        if (here.isEmpty()) faces.untag(listOf(photo.id), key.personId)
                                        else faces.remove(here, key.personId)
                                    })
                                    add(MenuAction("Move to…", Lucide.Users) { moving = photo })
                                    if (here.isNotEmpty()) {
                                        val cover = person.person.coverFaceId in here
                                        add(MenuAction(if (cover) "Is the cover" else "Use as cover", Lucide.CircleUser) {
                                            faces.setCover(key.personId, here.first())
                                        })
                                    }
                                }
                            },
                        )
                    }
                    moving?.let { photo ->
                        val here = facesIn(photo)
                        PersonPicker(
                            "Move to",
                            people.orEmpty().filter { it.id != key.personId && !it.person.hidden && it.listed },
                            faces::crop,
                            onDismiss = { moving = null },
                            // Someone only tagged here has no face, so the tag is what moves.
                            onPick = {
                                if (here.isEmpty()) faces.moveTags(listOf(photo.id), key.personId, it.id)
                                else faces.move(here, it.id)
                            },
                            // A new person needs a face to be known by.
                            onNew = if (here.isEmpty()) null else ({ faces.move(here, null) }),
                        )
                    }
                }
                entry<GridKey> { key ->
                    val album = openAlbum(model, key.bucketId)
                    val progress by model.indexing.collectAsStateWithLifecycle()
                    if (album != null) {
                        if (settings.sort.needsFeatures) {
                            LaunchedEffect(settings.sort, library.items.size) { model.index(key.bucketId) }
                        }
                        val sorting = progress?.takeIf { settings.sort.needsFeatures }
                        val names = namesByPhoto()
                        BusyOverlay(
                            busy = sorting != null,
                            label = "Looking at photos, ${sorting?.done} of ${sorting?.total}",
                            progress = sorting?.let { it.done.toFloat() / it.total },
                        ) {
                            GridScreen(
                                title = album.firstOrNull()?.bucketName ?: "Album",
                                photos = inOrder(album, names),
                                captions = names.takeIf { settings.sort == SortOrder.Person },
                                sort = settings.sort,
                                columns = settings.gridColumns,
                                canUndo = model.canUndo,
                                onColumns = { columns -> model.update { it.copy(gridColumns = columns) } },
                                onBin = model::binAll,
                                onLike = model::like,
                                onTag = ::tag,
                                onUndo = { model.undo() },
                                scrollTo = model.lastViewedId,
                                onSort = { order -> model.update { it.copy(sort = order) } },
                                onOpen = { backStack.add(ViewerKey(key.bucketId, it.id)) },
                                onFindSimilar = { backStack.add(SimilarKey(key.bucketId)) },
                                status = progress?.takeIf { settings.sort.needsFeatures }
                                    ?.let { "Looking at photos, ${it.done} of ${it.total}" },
                                onBack = ::back,
                            )
                        }
                    }
                }
                entry<ViewerKey> { key ->
                    val album = openAlbum(model, key.bucketId)
                    val liked by model.liked.collectAsStateWithLifecycle()
                    if (album != null) {
                        ViewerScreen(
                            namesOf = namesOf(),
                            onTag = { tag(listOf(it)) },
                            photos = inOrder(album, namesByPhoto()),
                            startId = key.photoId,
                            canUndo = model.canUndo,
                            onBin = model::bin,
                            liked = liked,
                            onLike = model::toggleLike,
                            onUndo = model::undo,
                            onViewed = { model.lastViewedId = it },
                            onClose = ::back,
                        )
                    }
                }
                entry<SimilarKey> { key ->
                    val result by model.similar.collectAsStateWithLifecycle()
                    val progress by model.indexing.collectAsStateWithLifecycle()
                    val comparing by model.comparing.collectAsStateWithLifecycle()
                    LaunchedEffect(key.bucketId, library.items) {
                        model.open(key.bucketId)
                        if (!library.loading) model.index(key.bucketId)
                    }
                    val current = result?.takeIf { it.bucketId == key.bucketId }
                    Column(Modifier.fillMaxSize()) {
                        BusyOverlay(
                            modifier = Modifier.weight(1f),
                            busy = current?.complete != true || progress != null,
                            label = progress?.let { "Looking at photos, ${it.done} of ${it.total}" }
                                ?: comparing?.let { "Comparing photos, ${(it * 100).toInt()}%" } ?: "Finding look-alikes",
                            progress = progress?.let { it.done.toFloat() / it.total } ?: comparing,
                        ) {
                            Column(Modifier.fillMaxSize()) {
                                SimilarScreen(
                                    title = "Similar",
                                    groups = result?.takeIf { it.bucketId == key.bucketId }?.groups,
                                    progress = progress,
                                    complete = result?.complete == true,
                                    canUndo = model.canUndo,
                                    onBin = model::binAll,
                                    onUndo = { model.undo() },
                                    modifier = Modifier.weight(1f),
                                    // From the bottom bar this is a top-level screen with no back arrow.
                                    onBack = if (key.bucketId == null) null else ::back,
                                )
                            }
                    }
                        if (key.bucketId == null) BottomBar(key, ::show)
                    }
                }
            },
        )
        // Above every screen: taking out someone's last photo leaves their page.
        removed?.let { removal ->
            UndoBar(
                "Removed from ${removal.person.label}",
                of = removal,
                onUndo = faces::undoRemoval,
                onTimeout = faces::forgetRemovals,
                // Clear of the tabs and the bin button.
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 112.dp),
            )
        }
    }
    tagging?.let { ids ->
        val people by faces.people.collectAsStateWithLifecycle()
        val photos = ids.toList()
        TagDialog(
            photos = ids.toSet(),
            people = people.orEmpty(),
            crop = faces::crop,
            onTag = { faces.tag(photos, it) },
            onUntag = { faces.untag(photos, it) },
            onNewName = { faces.tagName(photos, it) },
            onDismiss = { tagging = null },
        )
    }
}

private fun quickFade() = fadeIn(tween(FADE_MILLIS)) togetherWith fadeOut(tween(FADE_MILLIS))

private const val FADE_MILLIS = 150

private val NavKey.holdsStagedPhotos get() = this is GridKey || this is SimilarKey || this is PersonKey || this is SearchKey

/** The photos of an album in the chosen order, or null while they are being sorted. */
@Composable
private fun openAlbum(model: LibraryViewModel, bucketId: Long): List<MediaItem>? {
    LaunchedEffect(bucketId) { model.open(bucketId) }
    val album by model.openAlbum.collectAsStateWithLifecycle()
    return album?.takeIf { it.bucketId == bucketId }?.photos
}

@Composable
private fun BottomBar(current: NavKey, onSelect: (NavKey) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        @Composable
        fun Tab(label: String, icon: ImageVector, isCurrent: Boolean, key: NavKey) = Choice(
            label,
            isCurrent,
            Modifier.weight(1f).heightIn(min = 48.dp).semantics { selected = isCurrent },
            padding = 2.dp,
            icon = icon,
        ) { onSelect(key) }
        Tab("Albums", Lucide.Images, current == AlbumsKey, AlbumsKey)
        Tab("Similar", Lucide.Layers, current is SimilarKey, SimilarKey(null))
        Tab("People", Lucide.Users, current == PeopleKey, PeopleKey)
        Tab("Bin", Lucide.Trash2, current == BinKey, BinKey)
        Tab("Settings", Lucide.Settings, current == SettingsKey, SettingsKey)
    }
}
