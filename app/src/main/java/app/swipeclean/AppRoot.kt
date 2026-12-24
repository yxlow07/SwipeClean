package app.swipeclean

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import app.swipeclean.core.data.Settings
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.PhotoAccess
import app.swipeclean.feature.albums.AlbumGrid
import app.swipeclean.feature.bin.BinScreen
import app.swipeclean.feature.grid.GridScreen
import app.swipeclean.feature.permission.PermissionScreen
import app.swipeclean.feature.permission.SelectedOnlyNotice
import app.swipeclean.feature.settings.SettingsScreen
import app.swipeclean.feature.similar.SimilarScreen
import app.swipeclean.feature.viewer.ViewerScreen
import app.swipeclean.ui.component.BusyOverlay
import app.swipeclean.ui.component.Choice
import app.swipeclean.ui.component.IconAction
import app.swipeclean.ui.component.Message
import app.swipeclean.ui.component.TopBar
import app.swipeclean.ui.component.share
import app.swipeclean.ui.theme.Theme
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Settings
import kotlinx.serialization.Serializable

@Serializable
data object AlbumsKey : NavKey

@Serializable
data class GridKey(val bucketId: Long) : NavKey

@Serializable
data object BinKey : NavKey

@Serializable
data object SettingsKey : NavKey

/** [bucketId] is null for the whole library. */
@Serializable
data class SimilarKey(val bucketId: Long?) : NavKey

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

    NavDisplay(
        backStack = backStack,
        onBack = ::back,
        transitionSpec = { quickFade() },
        popTransitionSpec = { quickFade() },
        predictivePopTransitionSpec = { quickFade() },
        entryProvider = entryProvider {
            entry<AlbumsKey> {
                Column(Modifier.fillMaxSize()) {
                    TopBar("Albums") {
                        IconAction(Lucide.Settings, "Settings", { backStack.add(SettingsKey) })
                    }
                    if (access == PhotoAccess.Selected) SelectedOnlyNotice(model::refreshAccess)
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
                SettingsScreen(settings, silent, model::wouldExpire, onChange = model::update, onBack = ::back)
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
                    )
                    BottomBar(BinKey, ::show)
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
                    BusyOverlay(
                        busy = sorting != null,
                        label = "Looking at photos, ${sorting?.done} of ${sorting?.total}",
                        progress = sorting?.let { it.done.toFloat() / it.total },
                    ) {
                        GridScreen(
                            title = album.firstOrNull()?.bucketName ?: "Album",
                            photos = album,
                            sort = settings.sort,
                            columns = settings.gridColumns,
                            canUndo = model.canUndo,
                            onColumns = { columns -> model.update { it.copy(gridColumns = columns) } },
                            onBin = model::binAll,
                            onLike = model::like,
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
                        photos = album,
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
                LaunchedEffect(key.bucketId, library.items) {
                    model.open(key.bucketId)
                    if (!library.loading) model.index(key.bucketId)
                }
                val current = result?.takeIf { it.bucketId == key.bucketId }
                BusyOverlay(
                    busy = current?.complete != true || progress != null,
                    label = progress?.let { "Looking at photos, ${it.done} of ${it.total}" } ?: "Finding look-alikes",
                    progress = progress?.let { it.done.toFloat() / it.total },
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
                        if (key.bucketId == null) BottomBar(key, ::show)
                    }
                }
            }
        },
    )
}

private fun quickFade() = fadeIn(tween(FADE_MILLIS)) togetherWith fadeOut(tween(FADE_MILLIS))

private const val FADE_MILLIS = 150

private val NavKey.holdsStagedPhotos get() = this is GridKey || this is SimilarKey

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
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Choice("Albums", current == AlbumsKey) { onSelect(AlbumsKey) }
        Choice("Similar", current is SimilarKey) { onSelect(SimilarKey(null)) }
        Choice("Bin", current == BinKey) { onSelect(BinKey) }
    }
}
