package app.swipeclean.feature.people

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.swipeclean.SwipeCleanApp
import app.swipeclean.core.faces.FaceCrop
import app.swipeclean.core.faces.FaceFinder
import app.swipeclean.core.faces.FaceModels
import app.swipeclean.core.faces.FaceRef
import app.swipeclean.core.faces.FaceScanWorker
import app.swipeclean.core.faces.LISTED_FACES
import app.swipeclean.core.faces.Person
import app.swipeclean.core.faces.Removed
import app.swipeclean.core.faces.ScanState
import app.swipeclean.core.faces.Tag
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.thumbnail
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.launch

val Person.label: String get() = name ?: number?.let { "Face $it" } ?: "Unnamed"

/** One person with those of their faces whose photos can be shown. */
data class PersonInfo(
    val person: Person,
    val faces: List<FaceRef>,
    val photos: List<MediaItem>,
    /** When each photo became theirs, by media id. Missing or zero if that was not noted. */
    val added: Map<Long, Long> = emptyMap(),
) {
    /** Photos the last rescan gave them. */
    val fresh: Set<Long> get() = faces.filter { it.fresh }.mapTo(HashSet()) { it.mediaId }
    val id: Long get() = person.id
    val label: String get() = person.label
    /**
     * Listed on the People page; the rest wait under "Others". A number stays with someone whose
     * group has since shrunk, so it is not enough alone, unless you split that face off yourself.
     */
    val listed: Boolean
        get() = person.favourite || person.name != null ||
            (person.number != null && (photos.size >= LISTED_FACES || faces.any { it.byHand }))
    /** Null for someone you only tagged, with no face found. */
    val cover: FaceRef? get() = faces.firstOrNull { it.id == person.coverFaceId } ?: faces.maxByOrNull { it.score }
    /** What stands for them: a face, or failing that one of their photos. */
    fun picture(crop: (FaceRef) -> Any): Any {
        val model = cover?.let(crop) ?: return photos.first().thumbnail
        // Those listed are seen on every visit; hidden and other faces are cut as you open them.
        return if (model is FaceCrop) model.copy(keep = listed && !person.hidden) else model
    }
}

/** Favourites first, then largest first. People with nothing left to show are left out. */
fun peopleOf(
    people: List<Person>,
    faces: List<FaceRef>,
    items: List<MediaItem>,
    minSize: Float,
    tags: List<Tag>,
): List<PersonInfo> {
    val byId = items.associateBy { it.id }
    // The size slider is about faces found, not about what you said.
    val said = tags.mapTo(HashSet()) { it.mediaId to it.personId }
    val grouped = faces
        .filter { it.mediaId in byId && (it.size >= minSize || (it.mediaId to it.personId) in said) }
        .groupBy { it.personId }
    val tagged = tags.groupBy({ it.personId }, { it.mediaId })
    val saidAt = tags.associate { (it.mediaId to it.personId) to it.addedAt }
    return people.mapNotNull { person ->
        val mine = grouped[person.id].orEmpty()
        val photos = (mine.map { it.mediaId } + tagged[person.id].orEmpty())
            .distinct().mapNotNull(byId::get).sortedByDescending { it.takenAt }
        if (photos.isEmpty()) return@mapNotNull null
        // The first time each photo was theirs, whether by a face or by your word.
        val facesAt = mine.groupBy({ it.mediaId }, { it.addedAt })
        val added = photos.associate { photo ->
            val times = facesAt[photo.id].orEmpty() + listOfNotNull(saidAt[photo.id to person.id])
            photo.id to (times.minOrNull() ?: 0L)
        }
        PersonInfo(person, mine, photos, added)
    }.sortedWith(compareByDescending<PersonInfo> { it.person.favourite }.thenByDescending { it.photos.size })
}

private const val FACES_PAUSE_MILLIS = 500L
private const val UNDO_DEPTH = 10

/** How long the outcome of a rescan stays on screen. */
private const val RESULT_MS = 4000L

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

    private val finder = FaceFinder(app.contentResolver, store) { FaceModels(app) }

    /** True while tagged photos are being searched for faces. */
    val finding = MutableStateFlow(false)

    init {
        // Whoever you tag is looked for in that photo, including tags from before this was possible.
        viewModelScope.launch {
            combine(store.tags, items) { tags, items -> tags to items }.conflate().collect { (tags, items) ->
                val photos = items.associateBy { it.id }
                if (tags.none { !it.looked && photos[it.mediaId]?.isVideo == false }) return@collect
                finding.value = true
                try {
                    finder.find(photos, app.settings.settings.first().faceMatch)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("SwipeClean", "Searching tagged photos failed", e)
                } finally {
                    finding.value = false
                }
            }
        }
    }

    /** How far a rescan of the unnamed faces has got, from 0 to 1. Null when none is running. */
    val rescanning = MutableStateFlow<Float?>(null)
    /** How the last rescan ended. */
    val rescanResult = MutableStateFlow<String?>(null)

    fun rescanUnnamed() {
        if (rescanning.value != null) return
        rescanning.value = 0f
        rescanResult.value = null
        viewModelScope.launch {
            rescanResult.value = try {
                val merged = store.mergeUnnamed(app.settings.settings.first().faceMatch) { rescanning.value = it }
                when (merged) {
                    0 -> "No unnamed groups needed merging."
                    1 -> "Merged 1 group."
                    else -> "Merged $merged groups."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("SwipeClean", "Rescanning unnamed faces failed", e)
                "The rescan failed. Try again."
            } finally {
                rescanning.value = null
            }
            // Long enough to read, then out of the way.
            delay(RESULT_MS)
            rescanResult.value = null
        }
    }

    /** Clears their "new" marks. */
    fun seen(person: Long) {
        viewModelScope.launch { store.seen(person) }
    }

    fun findAgain(person: Long) = edit { store.lookAgain(person) }
    fun setFavourite(person: Long, favourite: Boolean) = edit { store.setFavourite(person, favourite) }

    fun crop(face: FaceRef): Any = FaceCrop(face.mediaId, face.left, face.top, face.right, face.bottom, face.size)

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
            forgetRemovals()
            app.settings.setFaceAlbums(emptySet())
            store.clear()
        }
    }

    /** The last few times someone was taken out of photos, newest last. */
    private val removals = MutableStateFlow(emptyList<Removed>())

    /** The removal the undo bar is offering to take back, or null when it is not showing. */
    val justRemoved = MutableStateFlow<Removed?>(null)

    fun tag(photos: List<Long>, person: Long) = edit { store.tag(photos, person) }
    fun tagName(photos: List<Long>, name: String) = edit { store.tagName(photos, name) }
    /** For someone only tagged: the tags go to [to]. Not a removal, so nothing to undo. */
    fun moveTags(photos: List<Long>, from: Long, to: Long) = edit {
        store.tag(photos, to)
        store.untag(photos, from)
    }

    fun untag(photos: List<Long>, person: Long) = edit { keep(store.untag(photos, person)) }

    fun nameFaces(faces: List<Long>, name: String) = edit { store.nameFaces(faces, name) }
    fun rename(person: Long, name: String) = edit { store.rename(person, name) }
    fun merge(from: Long, into: Long) = edit {
        // Putting something back could undo part of the merge.
        forgetRemovals()
        store.merge(from, into)
    }
    fun move(faces: List<Long>, to: Long?) = edit { store.move(faces, to) }
    fun breakUp(person: Long) = edit {
        // There is nobody left to put a removed face back with.
        forgetRemovals()
        store.breakUp(person)
    }
    fun remove(faces: List<Long>, from: Long) = edit { keep(store.remove(faces, from)) }
    fun setHidden(person: Long, hidden: Boolean) = edit { store.setHidden(person, hidden) }
    fun setCover(person: Long, face: Long) = edit { store.setCover(person, face) }

    private fun keep(removed: Removed?) {
        if (removed == null) return
        removals.value = (removals.value + removed).takeLast(UNDO_DEPTH)
        justRemoved.value = removed
    }

    /** Takes back the latest removal; the bar then offers the one before. */
    fun undoRemoval() {
        val last = removals.value.lastOrNull() ?: return
        removals.value = removals.value.dropLast(1)
        justRemoved.value = removals.value.lastOrNull()
        edit { store.putBack(last) }
    }

    /** Once the bar has gone, or what it would undo no longer makes sense. */
    fun forgetRemovals() {
        removals.value = emptyList()
        justRemoved.value = null
    }

    private fun edit(change: suspend () -> Unit) {
        viewModelScope.launch { change() }
    }
}
