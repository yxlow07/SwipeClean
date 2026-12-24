package app.swipeclean.core.similar

import app.swipeclean.core.data.Features
import app.swipeclean.core.media.MediaItem
import kotlin.math.sqrt

/*
 * Cosine similarity of two embeddings above which photos count as the same shot.
 * Measured on edited copies of 50 photographs: copies mostly scored 0.79 to 0.99 (blurred
 * ones as low as 0.59), unrelated photographs at most 0.50.
 */
/** Taken moments apart, so very likely retakes. */
private const val SIMILAR_IN_BURST = 0.72f
/** Taken at different times, so it takes more to call them alike. */
private const val SIMILAR = 0.82f
private const val BURST_MILLIS = 120_000L
/** A lower bar for photos whose outlines (hashes) already match. */
private const val SIMILAR_WITH_SAME_HASH = 0.70f
/** Flat images must be this close pixel for pixel: a copy or a resend, not just a layout. */
private const val SAME_FLAT_IMAGE = 1.0f
/** The model pays little attention to colour, so differently coloured pictures are ruled out. */
const val SAME_COLOURS = 8f
/** A shot this much softer than the best of its group is not worth keeping. */
private const val CLEARLY_BLURRED = 0.5f
private const val SAME_HASH_BITS = 6
/** Retakes and bursts happen close together, so embeddings are only compared this far apart. */
private const val TIME_WINDOW = 200

/** Look-alike photos. [best] is the one suggested to keep. */
data class SimilarGroup(val photos: List<MediaItem>, val best: MediaItem) {
    val extras: List<MediaItem> get() = photos.filter { it.id != best.id }
    val extraBytes: Long get() = extras.sumOf { it.sizeBytes }
}

/** What was learned about a photo, unless the file has changed since. */
private fun Map<Long, Features>.current(photo: MediaItem): Features? =
    this[photo.id]?.takeIf { it.modifiedAt == photo.modifiedAt }

private class Entry(val photo: MediaItem, val features: Features) {
    val norm = sqrt(features.embedding.sumOf { it * it }.toFloat())
}

private fun cosine(a: Entry, b: Entry): Float {
    val x = a.features.embedding
    val y = b.features.embedding
    var dot = 0
    for (i in 0 until minOf(x.size, y.size)) dot += x[i] * y[i]
    return if (a.norm == 0f || b.norm == 0f) 0f else dot / (a.norm * b.norm)
}

/**
 * Groups look-alikes, biggest saving first. Every photo is compared with the first photo
 * of a group, not with any member, so a chain of small changes cannot join unrelated ones.
 */
fun groupSimilar(photos: List<MediaItem>, features: Map<Long, Features>): List<SimilarGroup> {
    val entries = photos.sortedBy { it.takenAt }.mapNotNull { photo -> features.current(photo)?.let { Entry(photo, it) } }
    val taken = BooleanArray(entries.size)
    val groups = mutableListOf<SimilarGroup>()
    for (i in entries.indices) {
        if (taken[i]) continue
        val first = entries[i]
        val members = mutableListOf(first)
        for (j in i + 1 until entries.size) {
            if (taken[j]) continue
            val other = entries[j]
            val isMatch = if (first.features.flat.isNotEmpty() || other.features.flat.isNotEmpty()) {
                difference(first.features.flat, other.features.flat) <= SAME_FLAT_IMAGE
            } else {
                val sameHash = java.lang.Long.bitCount(first.features.hash xor other.features.hash) <= SAME_HASH_BITS
                val needed = when {
                    sameHash -> SIMILAR_WITH_SAME_HASH
                    other.photo.takenAt - first.photo.takenAt <= BURST_MILLIS -> SIMILAR_IN_BURST
                    else -> SIMILAR
                }
                (j - i <= TIME_WINDOW || sameHash) &&
                    colourDistance(first.features.colour, other.features.colour) <= SAME_COLOURS &&
                    cosine(first, other) >= needed
            }
            if (isMatch) {
                members += other
                taken[j] = true
            }
        }
        if (members.size > 1) {
            // Sharpness also rises with contrast, so it only rules out blur. Then the larger file wins.
            val sharpest = members.maxOf { it.features.sharpness }
            val best = members.filter { it.features.sharpness >= sharpest * CLEARLY_BLURRED }.maxBy { it.photo.sizeBytes }
            groups += SimilarGroup(members.map { it.photo }, best.photo)
        }
    }
    return groups.sortedByDescending { it.extraBytes }
}

/** Look-alikes side by side, biggest groups first, then everything else newest first. */
fun List<MediaItem>.bySimilarity(features: Map<Long, Features>): List<MediaItem> {
    val grouped = groupSimilar(this, features).flatMap { it.photos }
    val ids = grouped.mapTo(HashSet()) { it.id }
    return grouped + filter { it.id !in ids }.sortedByDescending { it.takenAt }
}

/** Blurriest first. Photos not looked at yet go last. */
fun List<MediaItem>.byBlur(features: Map<Long, Features>): List<MediaItem> =
    sortedBy { features.current(it)?.sharpness ?: Float.MAX_VALUE }
