package app.swipeclean.feature.people

import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.PersonSort
import app.swipeclean.core.media.byPerson
import app.swipeclean.core.data.Features
import app.swipeclean.core.similar.byBlur
import app.swipeclean.core.similar.bySimilarity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A person's photos in the chosen order, which the viewer follows too. */
fun PersonInfo.ordered(sort: PersonSort, features: Map<Long, Features>, names: Map<Long, String>): List<MediaItem> =
    when (sort) {
        PersonSort.Newest -> photos.sortedByDescending { it.takenAt }
        PersonSort.Oldest -> photos.sortedBy { it.takenAt }
        PersonSort.Largest -> photos.sortedByDescending { it.sizeBytes }
        PersonSort.Similar -> photos.bySimilarity(features)
        PersonSort.Blurriest -> photos.byBlur(features)
        PersonSort.People -> photos.byPerson(names)
        PersonSort.Added -> photos.sortedByDescending { added[it.id] ?: 0 }
    }

/**
 * The title of the stretch a tile belongs to, drawn as a line where it changes: the month taken
 * or the day added. Null where the order has nothing to do with time.
 */
fun stretch(sort: PersonSort, takenAt: Long, addedAt: Long, locale: Locale = Locale.getDefault()): String? {
    fun format(pattern: String, at: Long) = SimpleDateFormat(pattern, locale).format(Date(at))
    return when (sort) {
        PersonSort.Newest, PersonSort.Oldest -> format("MMMM yyyy", takenAt)
        PersonSort.Added -> if (addedAt == 0L) "Added earlier" else "Added ${format("d MMMM yyyy", addedAt)}"
        else -> null
    }
}
