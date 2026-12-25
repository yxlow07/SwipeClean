package app.swipeclean.core.search

import app.swipeclean.core.media.MediaItem
import java.time.Instant
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Picture matches are close together, so what counts is being near the best one. Measured on
 * public photos; to be tuned on real use.
 */
private const val FLOOR = 0.15f
private const val MARGIN = 0.10f
private const val MOST = 500

/** A stored embedding with its length worked out once. */
class Seen(private val bytes: ByteArray) {
    private val scale: Float = sqrt(bytes.sumOf { it.toInt() * it }.toFloat()).let { if (it == 0f) 0f else 1f / it }

    fun likeness(words: FloatArray): Float {
        var sum = 0f
        for (i in bytes.indices) sum += words[i] * bytes[i]
        return sum * scale
    }
}

/** What the index knows, by photo. Text is in small letters. */
class SearchData(val looks: Map<Long, Seen> = emptyMap(), val texts: Map<Long, String> = emptyMap())

/** Those of [photos] passing the filters. [people] holds the photos of everyone chosen. */
fun narrow(photos: List<MediaItem>, filters: List<Filter>, people: Set<Long>?, zone: ZoneId): List<MediaItem> =
    photos.filter { photo ->
        (people == null || photo.id in people) &&
            filters.all { filter ->
                when (filter) {
                    is Filter.InAlbum -> photo.bucketId in filter.bucketIds
                    is Filter.Dates -> filter.matches(Instant.ofEpochMilli(photo.takenAt).atZone(zone).toLocalDate())
                }
            }
    }

/**
 * Photos containing every word as text, newest first, then those looking most like the words.
 * Without words, everything, newest first.
 */
fun rank(photos: List<MediaItem>, words: String, embedding: FloatArray?, data: SearchData): List<MediaItem> {
    if (words.isBlank()) return photos.sortedByDescending { it.takenAt }
    // A word matches from its start: "pass" finds "passport" but not "compass".
    val wanted = words.lowercase().split(" ").filter { it.isNotEmpty() }
        .map { Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(it)) }
    val written = photos.filter { photo ->
        val text = data.texts[photo.id] ?: return@filter false
        wanted.all { it.containsMatchIn(text) }
    }.sortedByDescending { it.takenAt }
    if (embedding == null) return written

    val taken = written.mapTo(HashSet()) { it.id }
    val scored = photos.mapNotNull { photo ->
        if (photo.id in taken) return@mapNotNull null
        data.looks[photo.id]?.let { photo to it.likeness(embedding) }
    }
    val cut = max(FLOOR, (scored.maxOfOrNull { it.second } ?: 0f) - MARGIN)
    return written + scored.filter { it.second >= cut }.sortedByDescending { it.second }.take(MOST).map { it.first }
}
