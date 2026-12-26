package app.swipeclean.core.media

enum class SortOrder(val label: String) {
    Newest("Newest"), Oldest("Oldest"), Largest("Largest"), Similar("Similar"), Blurriest("Blurriest"), Person("People");

    /** These need the photos to have been looked at first. */
    val needsFeatures get() = this == Similar || this == Blurriest
}

/** The album orders, and when each photo became this person's. */
enum class PersonSort(val label: String) {
    Newest("Newest"), Oldest("Oldest"), Largest("Largest"), Similar("Similar"), Blurriest("Blurriest"),
    People("People"), Added("Added");

    /** These need the photos to have been looked at first. */
    val needsFeatures get() = this == Similar || this == Blurriest
}

data class Album(
    val id: Long,
    val name: String,
    val count: Int,
    val sizeBytes: Long,
    val cover: MediaItem,
    val hasVideo: Boolean = false,
)

/** Albums ordered by their newest photo. */
fun albumsOf(items: List<MediaItem>): List<Album> = items
    .groupBy { it.bucketId }
    .map { (id, photos) ->
        val newest = photos.maxBy { it.takenAt }
        Album(id, newest.bucketName, photos.size, photos.sumOf { it.sizeBytes }, newest, photos.any { it.isVideo })
    }
    .sortedByDescending { it.cover.takenAt }

/** The orders that only need what Android already knows. The others are in core/similar. */
fun List<MediaItem>.sorted(order: SortOrder): List<MediaItem> = when (order) {
    SortOrder.Newest -> sortedByDescending { it.takenAt }
    SortOrder.Oldest -> sortedBy { it.takenAt }
    SortOrder.Largest -> sortedByDescending { it.sizeBytes }
    SortOrder.Similar, SortOrder.Blurriest, SortOrder.Person -> sortedByDescending { it.takenAt }
}

/** "1.2 GB", "340 MB", "12 KB". */
fun formatSize(bytes: Long): String {
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1000 && unit < units.lastIndex) {
        value /= 1000
        unit++
    }
    val text = if (unit >= 3 && value < 100) "%.1f".format(java.util.Locale.US, value) else value.toLong().toString()
    return "$text ${units[unit]}"
}

fun photoCount(count: Int): String = if (count == 1) "1 photo" else "$count photos"

/** "Items" once a video is among them. */
fun itemCount(count: Int, hasVideo: Boolean): String = when {
    !hasVideo -> photoCount(count)
    count == 1 -> "1 item"
    else -> "$count items"
}

/** Photos of the same people together, in order of their names; those with nobody named last. */
fun List<MediaItem>.byPerson(names: Map<Long, String>): List<MediaItem> = sortedWith(
    compareBy<MediaItem> { names[it.id] == null }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { names[it.id].orEmpty() }
        .thenByDescending { it.takenAt },
)
