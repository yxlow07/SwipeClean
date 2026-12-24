package app.swipeclean.core.bin

import app.swipeclean.core.data.BinEntry
import app.swipeclean.core.media.MediaItem

/*
 * The decisions that can destroy photos, kept as plain functions so they can be tested.
 * A media ID can be reused (for example after Android rebuilds its media database), so an
 * entry only refers to a photo when the size and date still match.
 */

private const val DAY = 86_400_000L

/** Zero days means one minute. Only debug builds offer it, to test expiry. */
fun retentionMillis(days: Int): Long = if (days == 0) 60_000L else days * DAY

private fun BinEntry.isSamePhoto(item: MediaItem?): Boolean =
    item != null && item.sizeBytes == sizeBytes && item.takenAt == takenAt

data class Reconciliation(val forget: List<Long>, val nowTrashed: List<Long>)

/** Brings the bin's records in line with what Android reports. */
fun reconcile(entries: List<BinEntry>, present: List<MediaItem>, trashed: List<MediaItem>): Reconciliation {
    val presentById = present.associateBy { it.id }
    val trashedById = trashed.associateBy { it.id }
    val forget = mutableListOf<Long>()
    val nowTrashed = mutableListOf<Long>()
    for (entry in entries) {
        val id = entry.mediaId
        when {
            entry.isSamePhoto(trashedById[id]) -> if (entry.trashedAt == null) nowTrashed += id
            // Still in the library: fine while staged, restored elsewhere if it had been trashed.
            entry.isSamePhoto(presentById[id]) -> if (entry.trashedAt != null) forget += id
            else -> forget += id
        }
    }
    return Reconciliation(forget, nowTrashed)
}

/** The IDs among [entries] that are certainly in the trash as the photo that was recorded. */
fun verifiedInTrash(entries: List<BinEntry>, trashed: List<MediaItem>): List<Long> {
    val trashedById = trashed.associateBy { it.id }
    return entries.filter { it.trashedAt != null && it.isSamePhoto(trashedById[it.mediaId]) }.map { it.mediaId }
}

fun isExpired(entry: BinEntry, now: Long, retentionDays: Int): Boolean =
    entry.trashedAt != null && now - entry.trashedAt >= retentionMillis(retentionDays)

/** Whole days left, rounded up, so "1 day" is shown until the very end. */
fun daysLeft(trashedAt: Long, now: Long, retentionDays: Int): Int =
    ((trashedAt + retentionMillis(retentionDays) - now).coerceAtLeast(0) + DAY - 1).div(DAY).toInt()
