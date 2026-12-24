package app.swipeclean

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.swipeclean.core.data.Settings
import app.swipeclean.core.media.Album
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.PhotoAccess
import app.swipeclean.core.media.albumsOf
import app.swipeclean.core.media.photoAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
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

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SwipeCleanApp
    private val access = MutableStateFlow(application.photoAccess())

    val photoAccess: StateFlow<PhotoAccess> = access

    val settings: StateFlow<Settings?> =
        app.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val allImages = access.flatMapLatest { granted ->
        if (granted == PhotoAccess.None) flowOf(emptyList()) else app.media.changes().map { app.media.images() }
    }

    val library: StateFlow<Library> =
        combine(allImages, app.database.bin().observeAll()) { images, bin ->
            val binned = bin.mapTo(HashSet()) { it.mediaId }
            val visible = images.filter { it.id !in binned }
            Library(loading = false, items = visible, albums = albumsOf(visible))
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, Library())

    /** The photo last shown full screen, so the grid can scroll back to it. */
    var lastViewedId: Long? = null

    fun refreshAccess() {
        access.value = getApplication<Application>().photoAccess()
    }

    fun update(change: (Settings) -> Settings) {
        viewModelScope.launch { app.settings.update(change) }
    }
}
