package app.swipeclean

import android.app.Application
import android.app.PendingIntent
import android.provider.MediaStore
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.swipeclean.core.bin.daysLeft
import app.swipeclean.core.bin.isExpired
import app.swipeclean.core.data.BinEntry
import app.swipeclean.core.data.Features
import app.swipeclean.core.data.Settings
import app.swipeclean.core.media.Album
import app.swipeclean.core.media.LIKED_ALBUM
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.MediaUnavailableException
import app.swipeclean.core.media.PhotoAccess
import app.swipeclean.core.media.Snapshot
import app.swipeclean.core.media.SortOrder
import app.swipeclean.core.media.albumsOf
import app.swipeclean.core.media.photoAccess
import app.swipeclean.core.media.sorted
import app.swipeclean.core.similar.Progress
import app.swipeclean.core.similar.SimilarGroup
import app.swipeclean.core.similar.byBlur
import app.swipeclean.core.similar.bySimilarity
import app.swipeclean.core.similar.groupSimilar
import app.swipeclean.feature.bin.BinPhoto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class Library(
    val loading: Boolean = true,
    /** Photos that are neither trashed nor waiting to be. */
    val items: List<MediaItem> = emptyList(),
    val albums: List<Album> = emptyList(),
) {
    /** Photos of one album, or everything when [bucketId] is null. */
    fun album(bucketId: Long?): List<MediaItem> =
        if (bucketId == null) items else items.filter { it.bucketId == bucketId }
}

private data class OpenBucket(val bucketId: Long?)

data class AlbumPhotos(val bucketId: Long?, val photos: List<MediaItem>)

/** [complete] is false while some photos in scope have not been looked at. */
data class SimilarGroups(val bucketId: Long?, val groups: List<SimilarGroup>, val complete: Boolean)

private const val CHANGE_PAUSE_MILLIS = 300L
/** Android caps how many photos one request may name. */
private const val MOVE_LIMIT = 2000

@OptIn(ExperimentalCoroutinesApi::class)
/** What a comparison of photos is made from. */
private data class Comparison(
    val bucketId: Long?,
    val photos: List<MediaItem>,
    val features: Map<Long, Features>,
    val complete: Boolean,
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SwipeCleanApp
    private val access = MutableStateFlow(application.photoAccess())
    private val silent = MutableStateFlow(MediaStore.canManageMedia(application))

    val photoAccess: StateFlow<PhotoAccess> = access

    /** Whether Android lets the app trash and delete without asking each time. */
    val canManageMedia: StateFlow<Boolean> = silent

    val settings: StateFlow<Settings?> =
        app.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** What Android reports. Null until it has been read; a failed read keeps the last one. */
    /** Goes up when the set of shared photos may have changed. */
    private val selection = MutableStateFlow(0)

    /** What Android reports. A failed read keeps the last result. */
    private val device = combine(access, selection) { granted, _ -> granted }.flatMapLatest { granted ->
        if (granted == PhotoAccess.None) flowOf(Snapshot(emptyList(), emptyList()))
        else app.media.changes()
            .conflate()
            // The first change is read at once; a burst of them is read once or twice.
            .transform {
                readDevice()?.let { emit(it) }
                delay(CHANGE_PAUSE_MILLIS)
            }
    }.shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    private val entries = app.bin.entries

    val library: StateFlow<Library> =
        combine(device, entries) { device, entries ->
            val binned = entries.mapTo(HashSet()) { it.mediaId }
            val visible = device.images.filter { it.id !in binned }
            Library(loading = false, items = visible, albums = albumsOf(visible))
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, Library())

    /** Everything in the bin, soonest to expire first, then the ones not moved yet. */
    val bin: StateFlow<List<BinPhoto>> =
        combine(device, entries, settings.filterNotNull()) { device, entries, settings ->
            val byId = (device.images + device.trashed).associateBy { it.id }
            val now = System.currentTimeMillis()
            entries.mapNotNull { entry ->
                val photo = byId[entry.mediaId] ?: return@mapNotNull null
                BinPhoto(photo, entry.trashedAt?.let { daysLeft(it, now, settings.retentionDays) })
            }.sortedBy { it.daysLeft ?: Int.MAX_VALUE }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val binEntries = entries.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Photos swiped away but not yet moved to the system trash. */
    val staged: StateFlow<List<BinEntry>> = entries
        .map { list -> list.filter { it.trashedAt == null } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Liked, waiting to be moved. Moving waits until the album is left, so nothing jumps away. */
    val liked: StateFlow<Set<Long>> = app.settings.likes.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Android shows one request at a time; each waits for its answer. */
    private val asking = Mutex()
    private var answer: CompletableDeferred<Boolean>? = null

    /** Confirmation requests for the screen to launch. */
    private val requestChannel = Channel<PendingIntent>(Channel.BUFFERED)
    val requests = requestChannel.receiveAsFlow()

    /** Binned in this session, most recent last. Photos binned together are undone together. */
    private val undoStack = mutableStateListOf<List<Long>>()
    val canUndo: Boolean get() = undoStack.isNotEmpty()

    private val features = app.database.features().observeAll()
        .map { list -> list.associateBy { it.mediaId } }

    val indexing: StateFlow<Progress?> = app.indexer.progress

    /** The album being looked at. */
    private val openBucket = MutableStateFlow<OpenBucket?>(null)

    /** Features as of the last finished run, so an order does not shift under the user's finger. */
    private val settledFeatures = combine(features, indexing) { found, progress -> found to (progress == null) }
        // What is already known counts at once; after that, only finished runs.
        .scan(null as Map<Long, Features>?) { last, (found, settled) -> if (settled || last == null) found else last }
        .filterNotNull()
        .distinctUntilChanged()

    /** What is known about the look of each photo, for orders outside an album. */
    val known: StateFlow<Map<Long, Features>> =
        settledFeatures.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun analyse(photos: List<MediaItem>) = app.indexer.start(photos.filterNot { it.isVideo })

    /**
     * The open album in the chosen order, binned photos included. Binning therefore never
     * changes the order, and undo puts a photo back where it was.
     */
    private val ordered = combine(
        openBucket.filterNotNull(),
        settings.filterNotNull().map { it.sort }.distinctUntilChanged(),
    ) { open, sort -> open to sort }
        .flatMapLatest { (open, sort) ->
            val photos = device.map { snapshot -> snapshot.images.filter { open.bucketId == null || it.bucketId == open.bucketId } }
                .distinctUntilChanged()
            val order = if (sort.needsFeatures) {
                combine(photos, settledFeatures) { list, found ->
                    if (sort == SortOrder.Similar) list.bySimilarity(found) else list.byBlur(found)
                }
            } else {
                photos.map { it.sorted(sort) }
            }
            order.map { AlbumPhotos(open.bucketId, it) }
        }

    /** What the grid and the viewer show, so the two always agree. */
    val openAlbum: StateFlow<AlbumPhotos?> =
        combine(ordered, entries) { album, entries ->
            val binned = entries.mapTo(HashSet()) { it.mediaId }
            album.copy(photos = album.photos.filter { it.id !in binned })
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Look-alikes in the open album, or in the whole library. Groups do not move while
     * photos are being compared, so a tap always lands on what was seen.
     */
    private val compared = MutableStateFlow<Float?>(null)
    /** How far the comparing of photos has got, from 0 to 1. Null when it is not running. */
    val comparing: StateFlow<Float?> = compared

    val similar: StateFlow<SimilarGroups?> =
        combine(
            openBucket.filterNotNull(),
            library,
            settledFeatures,
            // Heard from again when a run ends, even one that saved nothing.
            indexing.map { it == null }.distinctUntilChanged(),
        ) { open, library, found, _ ->
            val photos = library.album(open.bucketId).filterNot { it.isVideo }
            val complete = photos.all { found[it.id]?.modifiedAt == it.modifiedAt || it.id in app.indexer.failed }
            Comparison(open.bucketId, photos, found, complete)
        }
            // Comparing takes a while, so not again for news that changes nothing.
            .distinctUntilChanged()
            .map { (bucketId, photos, found, complete) ->
                val groups = groupSimilar(photos, found) { compared.value = it }
                compared.value = null
                SimilarGroups(bucketId, groups, complete)
            }
            .conflate()
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun open(bucketId: Long?) {
        openBucket.value = OpenBucket(bucketId)
    }

    /** Looks at any photos in the album that have not been looked at yet. */
    fun index(bucketId: Long?) = app.indexer.start(library.value.album(bucketId).filterNot { it.isVideo })

    /** The photo last shown full screen, so the grid can scroll back to it. */
    var lastViewedId: Long? = null

    init {
        // Photos restored or deleted elsewhere must leave the bin.
        viewModelScope.launch { device.collect { reconcileNow() } }
    }

    fun bin(photo: MediaItem) = binAll(listOf(photo))

    fun binAll(photos: List<MediaItem>) {
        val ids = photos.map { it.id }
        undoStack += ids
        viewModelScope.launch {
            app.bin.stage(photos)
            app.settings.updateLikes { it - ids.toSet() }
        }
    }

    fun toggleLike(photo: MediaItem) {
        if (photo.bucketName == LIKED_ALBUM) return unlike(listOf(photo))
        viewModelScope.launch {
            app.settings.updateLikes { if (photo.id in it) it - photo.id else it + photo.id }
        }
    }

    /** A photo already moved goes back to the folder it came from. */
    private fun unlike(photos: List<MediaItem>) {
        val ids = photos.map { it.id }
        viewModelScope.launch {
            app.settings.updateLikes { it - ids.toSet() }
            val moved = photos.filter { it.bucketName == LIKED_ALBUM }.map { it.id }.take(MOVE_LIMIT)
            if (moved.isEmpty() || !ask(app.media.writeRequest(moved))) return@launch
            val back = app.media.moveBack(moved, app.settings.likedFrom.first())
            app.settings.updateLikedFrom { it - back.toSet() }
        }
    }

    /** Moves what was liked into the liked folder. */
    fun moveLiked() {
        viewModelScope.launch {
            val here = device.first().images.mapTo(HashSet()) { it.id }
            val pending = app.settings.likes.first()
            // Photos deleted elsewhere since they were liked are forgotten.
            if (access.value == PhotoAccess.All) app.settings.updateLikes { it - (pending - here) }
            val ids = pending.filter { it in here }.take(MOVE_LIMIT)
            if (ids.isEmpty() || !ask(app.media.writeRequest(ids))) return@launch
            val from = app.media.folders(ids)
            // Written down first: a move that is cut short must still be undoable.
            app.settings.updateLikedFrom { it + from }
            val moved = app.media.moveToLiked(ids)
            app.settings.updateLikes { it - moved.toSet() }
        }
    }

    private suspend fun ask(request: PendingIntent): Boolean = asking.withLock {
        val reply = CompletableDeferred<Boolean>()
        answer = reply
        requestChannel.send(request)
        reply.await()
    }

    fun onRequestResult(allowed: Boolean) {
        answer?.complete(allowed)
        reconcile()
    }

    /** For actions outside an album, where there is no leaving to wait for. */
    fun binNow(photos: List<MediaItem>) {
        val ids = photos.mapTo(HashSet()) { it.id }
        viewModelScope.launch {
            app.bin.stage(photos)
            app.settings.updateLikes { it - ids }
            moveStagedToTrash()
        }
    }

    /** Likes them all, or takes the like back when every one is in the liked folder already. */
    fun like(photos: List<MediaItem>) {
        if (photos.all { it.bucketName == LIKED_ALBUM }) return unlike(photos)
        val ids = photos.filter { it.bucketName != LIKED_ALBUM }.map { it.id }
        viewModelScope.launch { app.settings.updateLikes { it + ids } }
    }

    /** Takes back what was binned last and returns the first of those IDs. */
    fun undo(): Long? {
        val ids = undoStack.removeLastOrNull() ?: return null
        viewModelScope.launch { app.bin.unstage(ids) }
        return ids.firstOrNull()
    }

    fun moveStagedToTrash() {
        viewModelScope.launch {
            val request = app.bin.moveRequest() ?: return@launch
            undoStack.clear()
            ask(request)
        }
    }

    /** Staged photos are only unrecorded; trashed ones need Android to move them back. */
    fun restore(ids: Set<Long>) {
        viewModelScope.launch {
            val stagedIds = staged.value.map { it.mediaId }.filter { it in ids }
            if (stagedIds.isNotEmpty()) app.bin.unstage(stagedIds)
            try {
                app.bin.restoreRequest(ids)?.let { ask(it) }
            } catch (_: MediaUnavailableException) {
                // The photos stay in the bin; the user can try again.
            }
        }
    }

    fun delete(ids: Set<Long>) {
        viewModelScope.launch { requestDelete(ids) }
    }

    /** Called after a request closes and whenever the library changes. */
    fun reconcile() {
        viewModelScope.launch { reconcileNow() }
    }

    fun wouldExpire(days: Int): Int {
        val now = System.currentTimeMillis()
        return binEntries.value.count { isExpired(it, now, days) }
    }

    fun refreshAccess() {
        access.value = getApplication<Application>().photoAccess()
        if (access.value == PhotoAccess.Selected) selection.value++
    }

    fun onResume() {
        refreshAccess()
        silent.value = MediaStore.canManageMedia(getApplication())
        reconcile()
        purgeExpired()
    }

    fun update(change: (Settings) -> Settings) {
        viewModelScope.launch { app.settings.update(change) }
    }

    /** Expired photos already requested, so a delete that fails is not retried in a loop. */
    private val purgeRequested = mutableSetOf<Long>()

    /** Deletes what expired while the app was closed, when that needs no dialog. */
    private fun purgeExpired() {
        if (access.value != PhotoAccess.All || !silent.value) return
        viewModelScope.launch {
            val days = settings.filterNotNull().first().retentionDays
            if (!reconcileNow()) return@launch
            val expired = app.bin.expired(days) - purgeRequested
            purgeRequested += expired
            requestDelete(expired)
        }
    }

    private suspend fun readDevice(): Snapshot? = try {
        Snapshot(app.media.images(), app.media.trashed())
    } catch (_: MediaUnavailableException) {
        null
    }

    /** Only with access to all photos, or the ones not shared with the app would look deleted. */
    private suspend fun reconcileNow(): Boolean {
        if (access.value != PhotoAccess.All) return false
        return try {
            app.bin.reconcile()
            true
        } catch (_: MediaUnavailableException) {
            false
        }
    }

    private suspend fun requestDelete(ids: Set<Long>) {
        try {
            app.bin.deleteRequest(ids)?.let { ask(it) }
        } catch (_: MediaUnavailableException) {
            // Nothing is deleted when the trash cannot be read.
        }
    }
}
