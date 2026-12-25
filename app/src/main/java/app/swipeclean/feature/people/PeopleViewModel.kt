package app.swipeclean.feature.people

import app.swipeclean.core.faces.Tag
import app.swipeclean.core.media.thumbnail
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.swipeclean.SwipeCleanApp
import app.swipeclean.core.faces.FaceRef
import app.swipeclean.core.faces.FaceScanWorker
import app.swipeclean.core.faces.Person
import app.swipeclean.core.faces.ScanState
import app.swipeclean.core.media.MediaItem
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One person with those of their faces whose photos can be shown. */
data class PersonInfo(val person: Person, val faces: List<FaceRef>, val photos: List<MediaItem>) {
    val id: Long get() = person.id
    val label: String get() = person.name ?: person.number?.let { "Face $it" } ?: "Unnamed"
    /** Listed on the People page; the rest wait under "Others". */
    val listed: Boolean get() = person.name != null || person.number != null
    /** Null for someone you only tagged, with no face found. */
    val cover: FaceRef? get() = faces.firstOrNull { it.id == person.coverFaceId } ?: faces.maxByOrNull { it.score }
    /** What stands for them: a face, or failing that one of their photos. */
    fun picture(crop: (FaceRef) -> File): Any = cover?.let(crop) ?: photos.first().thumbnail
}

/** Largest first. People with nothing left to show are left out. */
fun peopleOf(
    people: List<Person>,
    faces: List<FaceRef>,
    items: List<MediaItem>,
    minSize: Float,
    tags: List<Tag>,
): List<PersonInfo> {
    val byId = items.associateBy { it.id }
    val grouped = faces.filter { it.size >= minSize && it.mediaId in byId }.groupBy { it.personId }
    // The size slider is about faces found, not about what you said.
    val tagged = tags.groupBy({ it.personId }, { it.mediaId })
    return people.mapNotNull { person ->
        val mine = grouped[person.id].orEmpty()
        val photos = (mine.map { it.mediaId } + tagged[person.id].orEmpty())
            .distinct().mapNotNull(byId::get).sortedByDescending { it.takenAt }
        if (photos.isEmpty()) return@mapNotNull null
        PersonInfo(person, mine, photos)
    }.sortedByDescending { it.photos.size }
}

private const val FACES_PAUSE_MILLIS = 500L

class PeopleViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SwipeCleanApp
    private val store = app.faces
    private val items = MutableStateFlow<List<MediaItem>>(emptyList())

    /** Null until read. */
    val people: StateFlow<List<PersonInfo>?> = combine(
        store.people,
        // A scan saves every few photos; reading every face that often would be wasted work.
        store.faces.conflate().transform {
            emit(it)
            delay(FACES_PAUSE_MILLIS)
        },
        items,
        app.settings.settings.map { it.minFaceSize }.distinctUntilChanged(),
        store.tags,
        ::peopleOf,
    )
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** The albums faces are looked for in. Null until read, empty until chosen. */
    val albums: StateFlow<Set<Long>?> =
        app.settings.faceAlbums.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val scan: StateFlow<ScanState?> =
        FaceScanWorker.state(application).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        // A new grouping strictness applies to the faces already found, without a rescan.
        viewModelScope.launch {
            app.settings.settings.map { it.faceMatch }.distinctUntilChanged().drop(1).collect { resume() }
        }
    }

    fun crop(face: FaceRef): File = store.crop(face.crop)

    /** The photos that exist and are not binned. */
    fun show(visible: List<MediaItem>) {
        items.value = visible
    }

    /** Picks up photos added since the last scan. Does nothing while one is running. */
    fun resume() {
        viewModelScope.launch {
            if (app.settings.faceAlbums.first().isNotEmpty()) FaceScanWorker.start(app)
        }
    }

    fun scan(albums: Set<Long>) {
        viewModelScope.launch {
            app.settings.setFaceAlbums(albums)
            // Another choice of albums is grouped as a whole again.
            store.forgetGrouping()
            FaceScanWorker.start(app, restart = true)
        }
    }

    /** Start over: the next visit to People asks for albums and scans afresh. */
    fun reset() {
        viewModelScope.launch {
            FaceScanWorker.stop(app)
            app.settings.setFaceAlbums(emptySet())
            store.clear()
        }
    }

    fun tag(photos: List<Long>, person: Long) = edit { store.tag(photos, person) }
    fun tagName(photos: List<Long>, name: String) = edit { store.tagName(photos, name) }
    fun untag(photos: List<Long>, person: Long) = edit { store.untag(photos, person) }

    fun nameFaces(faces: List<Long>, name: String) = edit { store.nameFaces(faces, name) }
    fun rename(person: Long, name: String) = edit { store.rename(person, name) }
    fun merge(from: Long, into: Long) = edit { store.merge(from, into) }
    fun move(faces: List<Long>, to: Long?) = edit { store.move(faces, to) }
    fun remove(faces: List<Long>, from: Long) = edit { store.remove(faces, from) }
    fun setHidden(person: Long, hidden: Boolean) = edit { store.setHidden(person, hidden) }
    fun setCover(person: Long, face: Long) = edit { store.setCover(person, face) }

    private fun edit(change: suspend () -> Unit) {
        viewModelScope.launch { change() }
    }
}
