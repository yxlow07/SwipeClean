package app.swipeclean.core.faces

import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * Average likeness above which faces are taken to be one person, unless you set it otherwise.
 * 0.30 kept more of one person together but mixed strangers into people on a real library.
 */
const val SAME_PERSON = 0.35f
/** Faces this alike are kept together as one look of a person. */
private const val SAME_LOOK = 0.55f
/** How much of the progress bar the first, quicker pass takes. */
private const val FIRST_SHARE = 0.2f
private const val PROGRESS_EVERY = 64

/** A face as the grouping sees it. [vector] has length 1. */
class FaceVector(
    val id: Long,
    val vector: FloatArray,
    /** Set when you decided who this is, or named or hid that person. Grouping keeps it there. */
    val owner: Long? = null,
    /** Who it is grouped under now. */
    val current: Long? = null,
    /** People you said this is not. */
    val banned: Set<Long> = emptySet(),
    /** Two faces in one photo are two people, unless you say otherwise. */
    val photo: Long? = null,
)

/** [person] is null for a group that needs a new person. */
data class Group(val person: Long?, val faces: List<Long>)

/**
 * A few faces that look much alike. A person can have several, say as a child and as an
 * adult, so that putting two people together does not blur both into an average neither
 * matches. Only sums are kept: the average likeness of two sets of unit vectors is the dot
 * product of their sums over the product of their sizes.
 */
private class Look(dimensions: Int, var owner: Long?) {
    val sum = FloatArray(dimensions)
    var size = 0
    val faces = ArrayList<Long>()
    val banned = HashSet<Long>()
    val photos = HashSet<Long>()
    /** While scanning, the person these belong to. */
    var person = 0L

    fun add(face: FaceVector) {
        for (i in sum.indices) sum[i] += face.vector[i]
        size++
        faces += face.id
        banned += face.banned
        face.photo?.let { photos += it }
    }

    fun take(other: Look) {
        for (i in sum.indices) sum[i] += other.sum[i]
        size += other.size
        faces += other.faces
        banned += other.banned
        photos += other.photos
        owner = owner ?: other.owner
    }

    private fun sharesPhoto(other: Look): Boolean {
        val (few, many) = if (photos.size <= other.photos.size) photos to other.photos else other.photos to photos
        return few.any { it in many }
    }

    fun likeness(vector: FloatArray): Float = dot(sum, vector) / size

    fun likeness(other: Look): Float = dot(sum, other.sum) / (size.toFloat() * other.size)

    /** Two people you told apart stay apart. */
    fun mayJoin(other: Look): Boolean {
        val mine = owner
        val theirs = other.owner
        if (mine != null && theirs != null && mine != theirs) return false
        if (mine != null && mine in other.banned) return false
        val oneOfYours = mine != null && mine == theirs
        if (!oneOfYours && sharesPhoto(other)) return false
        return theirs == null || theirs !in banned
    }
}

private fun dot(a: FloatArray, b: FloatArray): Float {
    // Four running sums, which the processor can work on side by side.
    var s0 = 0f
    var s1 = 0f
    var s2 = 0f
    var s3 = 0f
    var i = 0
    while (i + 3 < a.size) {
        s0 += a[i] * b[i]
        s1 += a[i + 1] * b[i + 1]
        s2 += a[i + 2] * b[i + 2]
        s3 += a[i + 3] * b[i + 3]
        i += 4
    }
    while (i < a.size) {
        s0 += a[i] * b[i]
        i++
    }
    return s0 + s1 + s2 + s3
}

private fun interface Score {
    /** How good candidate [index] is, or negative infinity if it will not do. */
    fun of(index: Int): Float
}

/** Comparing fewer than this is quicker on one core than shared between several. */
private const val SHARED_FROM = 1500

/** Half the cores, leaving the rest to the screen and to search indexing. */
private val WORKERS = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
private val workers by lazy {
    Executors.newFixedThreadPool(WORKERS) { Thread(it, "grouping").apply { isDaemon = true } }
}

/**
 * The highest scoring of [count] candidates, or -1 when none will do. Among equals the first
 * wins, or the last with [lastWins]. Many candidates are shared between several cores.
 */
private fun best(count: Int, lastWins: Boolean, score: Score): Int {
    fun within(from: Int, to: Int): Pair<Int, Float> {
        var at = -1
        var top = Float.NEGATIVE_INFINITY
        for (i in from until to) {
            val s = score.of(i)
            if (s > top || (lastWins && s == top && s > Float.NEGATIVE_INFINITY)) {
                at = i
                top = s
            }
        }
        return at to top
    }
    if (count < SHARED_FROM) return within(0, count).first
    // More pieces than threads, so that a slow core does not hold up the rest.
    val pieces = WORKERS * 4
    val found = workers.invokeAll(
        List(pieces) { part ->
            Callable { within((count.toLong() * part / pieces).toInt(), (count.toLong() * (part + 1) / pieces).toInt()) }
        },
    ).map { it.get() }
    var winner = -1 to Float.NEGATIVE_INFINITY
    for ((at, s) in found) {
        if (at >= 0 && (s > winner.second || (lastWins && s == winner.second))) winner = at to s
    }
    return winner.first
}

/** Places faces one at a time as the scan finds them. [known] already have a person. */
class Matcher(known: List<FaceVector>, private val threshold: Float = SAME_PERSON) {
    private val looks = ArrayList<Look>()

    init {
        known.groupBy { it.current!! }.forEach { (person, faces) ->
            val mine = ArrayList<Look>()
            for (face in faces) {
                val best = mine.maxByOrNull { it.likeness(face.vector) }
                if (best != null && best.likeness(face.vector) >= SAME_LOOK) best.add(face)
                else mine += Look(face.vector.size, face.owner).apply {
                    this.person = person
                    add(face)
                }
            }
            looks += mine
        }
    }

    /** How much this face looks like the closest one known. */
    fun closest(vector: FloatArray): Float = looks.maxOfOrNull { it.likeness(vector) } ?: 0f

    /**
     * The person this face belongs to; [newPerson] is called if it is nobody known.
     * [taken] are the people already found in the same photo.
     */
    suspend fun place(face: FaceVector, taken: Set<Long> = emptySet(), newPerson: suspend () -> Long): Long {
        var best: Look? = null
        var bestLikeness = threshold
        for (look in looks) {
            val likeness = look.likeness(face.vector)
            if (likeness >= bestLikeness && look.person !in face.banned && look.person !in taken) {
                best = look
                bestLikeness = likeness
            }
        }
        if (best != null && bestLikeness >= SAME_LOOK) {
            best.add(face)
            return best.person
        }
        val person = best?.person ?: newPerson()
        looks += Look(face.vector.size, face.owner).apply {
            this.person = person
            add(face)
        }
        return person
    }
}

/**
 * Regroups everything: average linkage, joining the most alike first. This avoids the chains
 * that build up when faces are placed one at a time, or joined by their closest pair.
 * Uses the nearest-neighbour chain, so it needs no table of every pair.
 */
fun group(
    faces: List<FaceVector>,
    threshold: Float = SAME_PERSON,
    /** Told how far it has got, from 0 to 1. May throw to give up. */
    onProgress: (Float) -> Unit = {},
): List<Group> {
    if (faces.isEmpty()) return emptyList()
    val dimensions = faces.first().vector.size

    // Start from tight looks, so there are far fewer things to compare.
    val start = ArrayList<Look>()
    val alike = SAME_LOOK.coerceAtLeast(threshold)
    faces.sortedBy { it.owner == null }.forEachIndexed { index, face ->
        if (index % PROGRESS_EVERY == 0) onProgress(FIRST_SHARE * index / faces.size)
        val at = best(start.size, lastWins = true) { i ->
            val look = start[i]
            val owner = look.owner
            // The likeness first: the other checks only matter for the few that pass it.
            val likeness = look.likeness(face.vector)
            val allowed = likeness >= alike &&
                (look.owner == face.owner || face.owner == null) &&
                (owner == null || owner !in face.banned) &&
                (face.photo !in look.photos || (owner != null && owner == face.owner))
            if (allowed) likeness else Float.NEGATIVE_INFINITY
        }
        (if (at >= 0) start[at] else Look(dimensions, face.owner).also { start += it }).add(face)
    }

    val done = join(start, threshold) { onProgress(FIRST_SHARE + (1 - FIRST_SHARE) * it) }

    // Keep each person's number and name on the group that holds most of their faces.
    val current = faces.associate { it.id to it.current }
    val owned = done.filter { it.owner != null }.groupBy { it.owner!! }
        .map { (person, looks) -> Group(person, looks.flatMap { it.faces }) }
    val taken = owned.mapTo(HashSet()) { it.person!! }
    val free = done.filter { it.owner == null }.sortedByDescending { it.size }.map { look ->
        val person = look.faces.groupingBy { current[it] }.eachCount()
            .filterKeys { it != null && it !in taken && it !in look.banned }
            .maxByOrNull { it.value }?.key
        if (person != null) taken += person
        Group(person, look.faces)
    }
    return owned + free
}

/**
 * Puts whole groups together where they are alike enough: none is ever split. Returns the
 * indexes of those that belong together, only where there are two or more.
 */
fun mergeGroups(
    groups: List<List<FaceVector>>,
    threshold: Float = SAME_PERSON,
    onProgress: (Float) -> Unit = {},
): List<List<Int>> {
    val start = groups.map { faces ->
        Look(faces.first().vector.size, faces.firstNotNullOfOrNull { it.owner }).apply { faces.forEach(::add) }
    }
    val indexOf = HashMap<Long, Int>()
    groups.forEachIndexed { index, faces -> faces.forEach { indexOf[it.id] = index } }
    return join(start, threshold, onProgress)
        .map { look -> look.faces.map { indexOf.getValue(it) }.distinct() }
        .filter { it.size > 1 }
}

/** Joins the most alike first until nothing left is alike enough. Changes [looks]. */
private fun join(looks: List<Look>, threshold: Float, onProgress: (Float) -> Unit): List<Look> {
    val open = looks.toMutableList()
    val done = ArrayList<Look>()
    val chain = ArrayList<Look>()
    var steps = 0
    while (open.isNotEmpty()) {
        if (steps++ % PROGRESS_EVERY == 0) {
            onProgress((looks.size - open.size).toFloat() / looks.size)
        }
        if (chain.isEmpty()) chain += open.last()
        val top = chain.last()
        val previous = chain.getOrNull(chain.size - 2)
        // Ties go to the previous one, which is what ends the chain.
        var near = previous?.takeIf { top.mayJoin(it) }
        var likeness = near?.let { top.likeness(it) } ?: -2f
        val atLeast = likeness
        val at = best(open.size, lastWins = false) { i ->
            val other = open[i]
            if (other === top) return@best Float.NEGATIVE_INFINITY
            val l = top.likeness(other)
            if (l > atLeast && top.mayJoin(other)) l else Float.NEGATIVE_INFINITY
        }
        if (at >= 0) {
            near = open[at]
            likeness = top.likeness(open[at])
        }
        when {
            // Nothing is close enough, and joining others can never bring one closer.
            near == null || likeness < threshold -> {
                chain.removeAt(chain.lastIndex)
                open.removeSame(top)
                done += top
            }
            near === previous -> {
                chain.removeAt(chain.lastIndex)
                chain.removeAt(chain.lastIndex)
                top.take(near)
                open.removeSame(near)
            }
            else -> chain += near
        }
    }
    return done
}

private fun <T> MutableList<T>.removeSame(item: T) {
    val at = indexOfFirst { it === item }
    set(at, last())
    removeAt(lastIndex)
}
