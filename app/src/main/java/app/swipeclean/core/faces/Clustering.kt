package app.swipeclean.core.faces

/**
 * Average likeness above which faces are taken to be one person, unless you set it otherwise.
 * 0.35 split many people in a real library; plan.md has the test behind this value.
 */
const val SAME_PERSON = 0.30f
/** Faces this alike are kept together as one look of a person. */
private const val SAME_LOOK = 0.55f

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

    fun likeness(vector: FloatArray): Float = dot(sum, vector) / size

    fun likeness(other: Look): Float = dot(sum, other.sum) / (size.toFloat() * other.size)

    /** Two people you told apart stay apart. */
    fun mayJoin(other: Look): Boolean {
        val mine = owner
        val theirs = other.owner
        if (mine != null && theirs != null && mine != theirs) return false
        if (mine != null && mine in other.banned) return false
        val oneOfYours = mine != null && mine == theirs
        if (!oneOfYours && photos.any { it in other.photos }) return false
        return theirs == null || theirs !in banned
    }
}

private fun dot(a: FloatArray, b: FloatArray): Float {
    var sum = 0f
    for (i in a.indices) sum += a[i] * b[i]
    return sum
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
fun group(faces: List<FaceVector>, threshold: Float = SAME_PERSON): List<Group> {
    if (faces.isEmpty()) return emptyList()
    val dimensions = faces.first().vector.size

    // Start from tight looks, so there are far fewer things to compare.
    val start = ArrayList<Look>()
    for (face in faces.sortedBy { it.owner == null }) {
        var best: Look? = null
        var bestLikeness = SAME_LOOK.coerceAtLeast(threshold)
        for (look in start) {
            if (look.owner != face.owner && face.owner != null) continue
            val owner = look.owner
            if (owner != null && owner in face.banned) continue
            if (face.photo in look.photos && (owner == null || owner != face.owner)) continue
            val likeness = look.likeness(face.vector)
            if (likeness >= bestLikeness) {
                best = look
                bestLikeness = likeness
            }
        }
        (best ?: Look(dimensions, face.owner).also { start += it }).add(face)
    }

    val open = start.toMutableList()
    val done = ArrayList<Look>()
    val chain = ArrayList<Look>()
    while (open.isNotEmpty()) {
        if (chain.isEmpty()) chain += open.last()
        val top = chain.last()
        val previous = chain.getOrNull(chain.size - 2)
        // Ties go to the previous one, which is what ends the chain.
        var near = previous?.takeIf { top.mayJoin(it) }
        var likeness = near?.let { top.likeness(it) } ?: -2f
        for (other in open) {
            if (other === top || !top.mayJoin(other)) continue
            val l = top.likeness(other)
            if (l > likeness) {
                near = other
                likeness = l
            }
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

private fun <T> MutableList<T>.removeSame(item: T) {
    val at = indexOfFirst { it === item }
    set(at, last())
    removeAt(lastIndex)
}
