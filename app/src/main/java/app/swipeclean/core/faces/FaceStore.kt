package app.swipeclean.core.faces

import android.graphics.Bitmap
import java.io.File
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A person is listed once this many faces are theirs; until then they wait under "Others". */
const val LISTED_FACES = 3
/** How long without an edit before a grouping that one interrupted begins again. */
private const val QUIET_MS = 3000L
/** An edit made a grouping in progress out of date. */
private class Outdated : RuntimeException()
/** SQLite takes a limited number of values in one statement. */
private const val CHUNK = 500
/** Embedding values are stored as one byte each; none comes near 1/4. */
private const val STEPS = 500f

/**
 * Found only by searching a photo for someone: too faint or small to judge other faces by,
 * or it would draw strangers in.
 */
private val Face.weak get() = score < MIN_SCORE || size < MIN_FACE / NORMAL_LOOK_PX

/** A quarter of the size of floats, which for tens of thousands of faces matters. */
fun FloatArray.toBytes(): ByteArray =
    ByteArray(size) { (this[it] * STEPS).roundToInt().coerceIn(-127, 127).toByte() }

/** Back to length 1. */
fun ByteArray.toVector(): FloatArray {
    var sum = 0f
    for (b in this) sum += b.toFloat() * b
    val length = sqrt(sum).coerceAtLeast(1f)
    return FloatArray(size) { this[it] / length }
}

/** What taking someone out of photos undid, for putting it back. */
class Removed(val person: Person, val faces: List<Face>, val tags: List<Tag>, val standIn: Long?)

/**
 * Everything remembered about faces. The scan and your edits both go through here, one at a
 * time, so neither writes over the other.
 */
private const val SAVED_AT_ONCE = 24

class FaceStore(val dao: FaceDao, private val crops: File) {
    private val lock = Mutex()
    /** Goes up with every edit, so a running scan knows to read again. */
    @Volatile var edits = 0
        private set

    val people = dao.observePeople()
    val faces = dao.observeFaces()
    val tags = dao.observeTags()

    /** The small square picture of one face. */
    fun crop(name: String): File = File(crops.apply { mkdirs() }, name)

    suspend fun <T> writing(block: suspend () -> T): T = lock.withLock { block() }

    /** Forgets every face, person and correction. The photos themselves are not touched. */
    suspend fun clear() = lock.withLock {
        dao.clearTags()
        dao.clearRejections()
        dao.clearFaces()
        dao.clearScans()
        dao.clearPeople()
        crops.deleteRecursively()
        edits++
    }

    private suspend fun editing(block: suspend () -> Unit) = lock.withLock {
        block()
        dao.prunePeople()
        number()
        edits++
    }

    // An edit fixes the faces the people involved have now; regrouping leaves those alone.
    // Faces found later stay free to be placed again.

    suspend fun rename(personId: Long, name: String) = editing {
        dao.lock(listOf(personId))
        change(personId) { it.copy(name = name.trim().ifEmpty { null }) }
    }

    /**
     * Destroys a group: each of its faces becomes an unnamed one of its own, to be sorted
     * again. The name and tags go; the photos are not touched.
     */
    suspend fun breakUp(personId: Long) = editing {
        for (face in dao.faces().filter { it.personId == personId }) {
            dao.assign(listOf(face.id), dao.insert(Person()), byHand = false, at = face.addedAt)
        }
        dao.dropTagsOf(personId)
        dao.deletePerson(personId)
    }

    suspend fun setHidden(personId: Long, hidden: Boolean) = editing {
        dao.lock(listOf(personId))
        change(personId) { it.copy(hidden = hidden) }
    }

    suspend fun setFavourite(personId: Long, favourite: Boolean) = editing {
        dao.lock(listOf(personId))
        change(personId) { it.copy(favourite = favourite) }
    }

    /** Searches the photos someone is tagged in once more. */
    suspend fun lookAgain(personId: Long) = lock.withLock { dao.lookAgain(personId) }

    /**
     * For a photo you said [personId] is in: gives them the face there that looks most like
     * theirs, either one of nobody you named, starred or hid, or one of [found] by a harder look.
     */
    suspend fun claim(
        mediaId: Long,
        personId: Long,
        found: List<FoundFace>,
        atLeast: Float,
        savePicture: (FoundFace, File) -> Unit,
    ) = lock.withLock {
        // You may have changed your mind while the photo was being searched.
        val tags = dao.tags().filter { it.mediaId == mediaId }
        if (tags.none { it.personId == personId }) return@withLock
        val there = dao.facesOf(mediaId)
        dao.markLooked(mediaId, personId)
        if (there.any { it.personId == personId }) return@withLock

        // Faces in a numbered group are only the grouping's guess, even one you merged.
        val spoken = dao.people().filter { it.name != null || it.favourite || it.hidden }.mapTo(HashSet()) { it.id }
        val rejected = dao.rejections().filter { it.personId == personId }.mapTo(HashSet()) { it.faceId }
        val free = there.filter { it.personId !in spoken && it.id !in rejected }
        val fresh = found.filter { face -> there.none { overlap(it, face) > 0.5f } }
        // Each either a face already there or a new one.
        val candidates: List<Pair<Face?, FoundFace?>> = free.map { it to null } + fresh.map { null to it }
        fun vector(candidate: Pair<Face?, FoundFace?>) =
            candidate.first?.embedding?.toVector() ?: candidate.second!!.embedding

        val known = dao.facesFor(personId).filterNot { it.weak }
            .map { FaceVector(it.id, it.embedding.toVector(), current = personId) }
        val best = if (known.isNotEmpty()) {
            val matcher = Matcher(known)
            candidates.maxByOrNull { matcher.closest(vector(it)) }?.takeIf { matcher.closest(vector(it)) >= atLeast }
        } else {
            // Nothing to compare with: only when there is no doubt who is meant.
            val others = tags.map { it.personId }.filter { other -> other != personId && there.none { it.personId == other } }
            // A faint or stray detection does not make it doubtful.
            candidates.filter { (face, new) -> face?.weak != true && (new == null || new.score >= MIN_SCORE) }
                .singleOrNull().takeIf { others.isEmpty() }
        } ?: return@withLock

        val (face, new) = best
        if (face != null) {
            dao.assign(listOf(face.id), personId, byHand = true, at = System.currentTimeMillis())
        } else if (new != null) {
            val name = "${UUID.randomUUID()}.jpg"
            savePicture(new, crop(name))
            dao.insert(
                Face(
                    mediaId = mediaId,
                    left = new.left,
                    top = new.top,
                    right = new.right,
                    bottom = new.bottom,
                    score = new.score,
                    size = new.size,
                    embedding = new.embedding.toBytes(),
                    personId = personId,
                    crop = name,
                    byHand = true,
                    addedAt = System.currentTimeMillis(),
                ),
            )
        }
        // Now there is something to compare with, so photos given up on are worth another look.
        if (known.isEmpty()) dao.lookAgain(personId)
        dao.prunePeople()
        number()
        edits++
    }

    suspend fun setCover(personId: Long, faceId: Long) = editing { change(personId) { it.copy(coverFaceId = faceId) } }

    /** Every face of [from] becomes [into]'s, who keeps their own name if they have one. */
    suspend fun merge(from: Long, into: Long) = editing {
        if (from == into) return@editing
        dao.lock(listOf(into))
        val moved = dao.faces().filter { it.personId == from }.map { it.id }
        moved.chunked(CHUNK).forEach {
            dao.assign(it, into, byHand = true, at = System.currentTimeMillis())
            dao.unreject(it, into)
        }
        val old = dao.people().firstOrNull { it.id == from }
        change(into) { it.copy(name = it.name ?: old?.name, favourite = it.favourite || old?.favourite == true) }
        dao.moveTags(from, into)
        dao.dropTagsOf(from)
        dao.deletePerson(from)
    }

    /** Gives faces to [to], or to a new person when it is null. */
    suspend fun move(faceIds: List<Long>, to: Long?) = editing {
        val target = to ?: dao.insert(Person())
        dao.lock(listOf(target))
        faceIds.chunked(CHUNK).forEach {
            dao.assign(it, target, byHand = true, at = System.currentTimeMillis())
            dao.unreject(it, target)
        }
        // Someone you made yourself is listed even with a single face.
        if (to == null) {
            val number = nextNumber()
            change(target) { it.copy(number = number) }
        }
    }

    /** These faces only are whoever has this name, who is made if nobody does. */
    suspend fun nameFaces(faceIds: List<Long>, name: String) = editing {
        val wanted = name.trim()
        if (wanted.isEmpty() || faceIds.isEmpty()) return@editing
        val target = dao.people().firstOrNull { it.name.equals(wanted, ignoreCase = true) }?.id
            ?: dao.insert(Person(name = wanted))
        dao.lock(listOf(target))
        faceIds.chunked(CHUNK).forEach {
            dao.assign(it, target, byHand = true, at = System.currentTimeMillis())
            dao.unreject(it, target)
        }
    }

    /**
     * "Not this person": they go to an unnamed face of their own, which stays for you to name
     * or hide. They are never put back.
     */
    suspend fun remove(faceIds: List<Long>, from: Long): Removed? {
        var removed: Removed? = null
        editing {
            val person = dao.people().firstOrNull { it.id == from } ?: return@editing
            val wanted = faceIds.toHashSet()
            val faces = dao.facesFor(from).filter { it.id in wanted }
            if (faces.isNotEmpty()) removed = Removed(person, faces, emptyList(), takeAway(faceIds, from))
        }
        return removed
    }

    /** Returns who the faces went to. */
    private suspend fun takeAway(faceIds: List<Long>, from: Long): Long {
        dao.lock(listOf(from))
        dao.reject(faceIds.map { Rejection(it, from) })
        // Numbered, so it is listed, and set by hand, so grouping leaves it where it is.
        val other = dao.insert(Person(number = nextNumber()))
        faceIds.chunked(CHUNK).forEach { dao.assign(it, other, byHand = true, at = System.currentTimeMillis()) }
        return other
    }

    /** Puts back what [remove] or [untag] took away. */
    suspend fun putBack(removed: Removed) = editing {
        val id = removed.person.id
        if (dao.people().none { it.id == id }) dao.insert(removed.person)
        removed.faces.forEach {
            dao.assign(listOf(it.id), id, byHand = true, at = it.addedAt)
            dao.unreject(listOf(it.id), id)
        }
        if (removed.tags.isNotEmpty()) dao.tag(removed.tags)
        // Whoever held the faces meanwhile may have been numbered, so pruning would keep them.
        removed.standIn?.let { other ->
            val unused = dao.facesFor(other).isEmpty() && dao.tags().none { it.personId == other }
            if (unused && dao.people().any { it.id == other && it.name == null }) dao.deletePerson(other)
        }
    }

    /** Says [personId] is in these photos, whether or not a face of theirs was found there. */
    suspend fun tag(mediaIds: List<Long>, personId: Long) = editing { addTags(mediaIds, personId) }

    /** Tags whoever has this name, making them if nobody does. */
    suspend fun tagName(mediaIds: List<Long>, name: String) = editing {
        val wanted = name.trim()
        if (wanted.isEmpty()) return@editing
        val person = dao.people().firstOrNull { it.name.equals(wanted, ignoreCase = true) }?.id
            ?: dao.insert(Person(name = wanted))
        addTags(mediaIds, person)
    }

    private suspend fun addTags(mediaIds: List<Long>, personId: Long) {
        // Who they are is now your word, which regrouping leaves alone.
        dao.lock(listOf(personId))
        dao.tag(mediaIds.map { Tag(it, personId, addedAt = System.currentTimeMillis()) })
    }

    /** They are not in these photos: tags go, and so does any face found for them there. */
    suspend fun untag(mediaIds: List<Long>, personId: Long): Removed? {
        var removed: Removed? = null
        editing {
            val person = dao.people().firstOrNull { it.id == personId } ?: return@editing
            val there = mediaIds.toHashSet()
            val tags = dao.tags().filter { it.personId == personId && it.mediaId in there }
            val faces = dao.facesFor(personId).filter { it.mediaId in there }
            if (tags.isEmpty() && faces.isEmpty()) return@editing
            mediaIds.chunked(CHUNK).forEach { dao.untag(it, personId) }
            val standIn = if (faces.isEmpty()) null else takeAway(faces.map { it.id }, personId)
            removed = Removed(person, faces, tags, standIn)
        }
        return removed
    }

    /** Forgets faces of photos that no longer exist anywhere on the phone. */
    suspend fun forget(mediaIds: List<Long>) = editing {
        val gone = mediaIds.toHashSet()
        val names = mediaIds.chunked(CHUNK).flatMap { dao.cropsOf(it) }
        val faces = faces.first().filter { it.mediaId in gone }.map { it.id }
        faces.chunked(CHUNK).forEach {
            dao.deleteFaces(it)
            dao.deleteRejections(it)
        }
        mediaIds.chunked(CHUNK).forEach {
            dao.deleteScans(it)
            dao.deleteTags(it)
        }
        names.forEach { crop(it).delete() }
    }

    /** Numbers those who now have enough faces. Call while [writing]. */
    suspend fun number() {
        val counts = dao.counts().associate { it.personId to it.faces }
        var next = nextNumber()
        dao.people()
            .filter { it.number == null && (counts[it.id] ?: 0) >= LISTED_FACES }
            .sortedByDescending { counts[it.id] }
            .forEach { dao.update(it.copy(number = next++)) }
    }

    private suspend fun nextNumber(): Int = (dao.people().maxOfOrNull { it.number ?: 0 } ?: 0) + 1

    private suspend fun change(personId: Long, edit: (Person) -> Person) {
        dao.people().firstOrNull { it.id == personId }?.let { dao.update(edit(it)) }
    }

    /** Everyone's faces in the form grouping needs. Call while [writing]. */
    suspend fun vectors(): List<FaceVector> {
        val rejected = dao.rejections().groupBy({ it.faceId }, { it.personId })
        // Grouping may take a guessed face away from someone named, but never gives them one.
        val named = dao.people().filter { it.name != null }.mapTo(HashSet()) { it.id }
        return dao.faces().filterNot { it.weak }.map { face ->
            FaceVector(
                id = face.id,
                vector = face.embedding.toVector(),
                owner = face.personId.takeIf { face.byHand },
                current = face.personId,
                banned = rejected[face.id].orEmpty().toSet() + (named - face.personId),
                photo = face.mediaId,
            )
        }
    }

    /** New faces placed since everything was last looked at; kept across restarts. */
    /** The threshold the last full grouping used. Missing when one is owed. */
    private val grouped get() = File(crops.apply { mkdirs() }, "grouped")

    /**
     * Saves the picture of any face that has none, as after the version that did not keep them.
     * The face that stands for each person comes first, so People fills in at once.
     */
    suspend fun restoreCrops(picture: (mediaId: Long) -> Bitmap?) = withContext(Dispatchers.IO) {
        val missing = dao.faces().filter { it.crop.isEmpty() || !crop(it.crop).isFile }
        if (missing.isEmpty()) return@withContext
        val chosen = dao.people().associate { it.id to it.coverFaceId }
        val covers = missing.groupBy { it.personId }.values.sortedByDescending { it.size }
            .map { theirs -> theirs.firstOrNull { it.id == chosen[it.personId] } ?: theirs.maxBy { it.score } }
        val first = covers.mapTo(HashSet()) { it.id }
        val saved = mutableListOf<Pair<Long, String>>()
        for (faces in listOf(covers, missing.filterNot { it.id in first })) {
            for ((mediaId, inPhoto) in faces.groupBy { it.mediaId }) {
                ensureActive()
                val photo = picture(mediaId) ?: continue
                for (face in inPhoto) {
                    // A new name, so that a screen which found nothing under the old one looks again.
                    val name = "${UUID.randomUUID()}.jpg"
                    saveCrop(photo, face.left, face.top, face.right, face.bottom, crop(name))
                    saved += face.id to name
                }
                if (saved.size >= SAVED_AT_ONCE) {
                    dao.setCrops(saved.toList())
                    saved.clear()
                }
            }
            dao.setCrops(saved.toList())
            saved.clear()
        }
    }

    /** Whether faces joining someone are news. Not during the first scan, when everything is. */
    val marksNew: Boolean get() = grouped.exists()

    /** You have looked at them: nothing of theirs is new any more. */
    suspend fun seen(personId: Long) = lock.withLock { dao.clearFresh(personId) }

    fun forgetGrouping() {
        grouped.delete()
    }

    /** New faces are only compared with the people already there, so this is rarely needed. */
    suspend fun groupIfDue(threshold: Float, onProgress: (Float) -> Unit = {}) {
        if (runCatching { grouped.readText() }.getOrNull() != threshold.toString()) regroup(threshold, onProgress)
    }

    /**
     * Looks at everything again. Names and your corrections stay. The slow part runs without
     * holding up your edits; if you make one meanwhile, it starts over with it included.
     * [onProgress] is told how far it has got, from 0 to 1.
     */
    suspend fun regroup(threshold: Float = SAME_PERSON, onProgress: (Float) -> Unit = {}): Unit =
        withContext(Dispatchers.Default) {
            val job = coroutineContext
            while (true) {
                val (faces, seen) = writing { vectors() to edits }
                val groups = try {
                    group(faces, threshold) { done ->
                        job.ensureActive()
                        if (edits != seen) throw Outdated()
                        onProgress(done)
                    }
                } catch (e: Outdated) {
                    awaitQuiet()
                    continue
                }
                val done = writing {
                    if (edits != seen) return@writing false
                    apply(faces, groups)
                    grouped.writeText(threshold.toString())
                    true
                }
                if (done) return@withContext
            }
        }

    /**
     * Puts unnamed groups that look alike together. Nobody named, starred or hidden gains or
     * loses a face, no group is split, and a face you said was not someone stays waiting.
     * Returns how many groups were merged into another.
     */
    suspend fun mergeUnnamed(threshold: Float, onProgress: (Float) -> Unit = {}): Int =
        withContext(Dispatchers.Default) {
            val job = coroutineContext
            var merged: Int? = null
            while (merged == null) {
                val (groups, seen) = writing { unnamedGroups() to edits }
                val together = try {
                    mergeGroups(groups, threshold) { done ->
                        job.ensureActive()
                        if (edits != seen) throw Outdated()
                        onProgress(done)
                    }
                } catch (e: Outdated) {
                    awaitQuiet()
                    continue
                }
                merged = writing {
                    if (edits != seen) return@writing null
                    val count = together.sumOf { indexes -> mergeInto(indexes.map { groups[it] }) }
                    dao.prunePeople()
                    number()
                    edits++
                    count
                }
            }
            merged
        }

    /** The faces of each person who is nobody in particular yet. Call while [writing]. */
    private suspend fun unnamedGroups(): List<List<FaceVector>> {
        val free = dao.people().filter { it.name == null && !it.hidden && !it.favourite }.mapTo(HashSet()) { it.id }
        val turnedAway = dao.rejections().mapTo(HashSet()) { it.faceId }
        return vectors().groupBy { it.current!! }
            .filter { (person, faces) -> person in free && faces.none { it.id in turnedAway } }
            .values.toList()
    }

    /** Moves the faces and tags of [groups] to one of them: one you made, else the largest. */
    private suspend fun mergeInto(groups: List<List<FaceVector>>): Int {
        val keep = groups.maxWith(compareBy<List<FaceVector>> { group -> group.any { it.owner != null } }.thenBy { it.size })
        val into = keep.first().current!!
        for (group in groups) {
            if (group === keep) continue
            val from = group.first().current!!
            val ids = group.map { it.id }
            ids.chunked(CHUNK).forEach {
                dao.regroup(it, into, System.currentTimeMillis())
                dao.markFresh(it)
            }
            dao.moveTags(from, into)
            dao.dropTagsOf(from)
        }
        return groups.size - 1
    }

    private suspend fun awaitQuiet() {
        // No use starting over while you are still making changes.
        do {
            val last = edits
            delay(QUIET_MS)
        } while (edits != last)
    }

    private suspend fun apply(faces: List<FaceVector>, groups: List<Group>) {
        val before = faces.associate { it.id to it.current }
        for (found in groups) {
            val person = found.person ?: dao.insert(Person())
            found.faces.filter { before[it] != person }.chunked(CHUNK).forEach {
                dao.regroup(it, person, System.currentTimeMillis())
                // Joining someone already there is news; making up a new group is not.
                if (found.person != null && marksNew) dao.markFresh(it)
            }
        }
        dao.prunePeople()
        number()
    }
}
