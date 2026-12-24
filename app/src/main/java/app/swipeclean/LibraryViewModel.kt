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
import app.swipeclean.core.data.Settings
import app.swipeclean.core.media.Album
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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

data class SimilarGroups(val bucketId: Long?, val groups: List<SimilarGroup>)

@OptIn(ExperimentalCoroutinesApi::class)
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
    private val device = access.flatMapLatest { granted ->
        if (granted == PhotoAccess.None) flowOf(Snapshot(emptyList(), emptyList()))
        else app.media.changes().mapNotNull { readDevice() }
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

    /** Its photos in the chosen order, so the grid and the viewer always agree. */
    val openAlbum: StateFlow<AlbumPhotos?> =
        combine(openBucket.filterNotNull(), library, settings.filterNotNull(), features) { open, library, settings, features ->
            val photos = library.album(open.bucketId)
            val ordered = when (settings.sort) {
                SortOrder.Similar -> photos.bySimilarity(features)
                SortOrder.Blurriest -> photos.byBlur(features)
                else -> photos.sorted(settings.sort)
            }
            AlbumPhotos(open.bucketId, ordered)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Look-alikes in the open album, or in the whole library. */
    val similar: StateFlow<SimilarGroups?> =
        combine(openBucket.filterNotNull(), library, features) { open, library, features ->
            SimilarGroups(open.bucketId, groupSimilar(library.album(open.bucketId), features))
        }
            .conflate()
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun open(bucketId: Long?) {
        openBucket.value = OpenBucket(bucketId)
    }

    /** Looks at any photos in the album that have not been looked at yet. */
    fun index(bucketId: Long?) = app.indexer.start(library.value.album(bucketId))

    /** The photo last shown full screen, so the grid can scroll back to it. */
    var lastViewedId: Long? = null

    init {
        // Photos restored or deleted elsewhere must leave the bin.
        viewModelScope.launch { device.collect { reconcileWith(it) } }
    }

    fun bin(photo: MediaItem) = binAll(listOf(photo))

    fun binAll(photos: List<MediaItem>) {
        undoStack += photos.map { it.id }
        viewModelScope.launch { app.bin.stage(photos) }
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
            requestChannel.send(request)
        }
    }

    /** Staged photos are only unrecorded; trashed ones need Android to move them back. */
    fun restore(ids: Set<Long>) {
        viewModelScope.launch {
            val stagedIds = staged.value.map { it.mediaId }.filter { it in ids }
            if (stagedIds.isNotEmpty()) app.bin.unstage(stagedIds)
            try {
                app.bin.restoreRequest(ids)?.let { requestChannel.send(it) }
            } catch (_: MediaUnavailableException) {
                // The photos stay in the bin; the user can try again.
            }
        }
    }

    fun delete(ids: Set<Long>) {
        viewModelScope.launch { requestDelete(ids) }
    }

    /** Called after a request closes. */
    fun reconcile() {
        viewModelScope.launch { readDevice()?.let { reconcileWith(it) } }
    }

    fun wouldExpire(days: Int): Int {
        val now = System.currentTimeMillis()
        return binEntries.value.count { isExpired(it, now, days) }
    }

    fun refreshAccess() {
        access.value = getApplication<Application>().photoAccess()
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
            reconcileWith(readDevice() ?: return@launch)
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
    private suspend fun reconcileWith(snapshot: Snapshot) {
        if (access.value == PhotoAccess.All) app.bin.reconcile(snapshot)
    }

    private suspend fun requestDelete(ids: Set<Long>) {
        try {
            app.bin.deleteRequest(ids)?.let { requestChannel.send(it) }
        } catch (_: MediaUnavailableException) {
            // Nothing is deleted when the trash cannot be read.
        }
    }
}
