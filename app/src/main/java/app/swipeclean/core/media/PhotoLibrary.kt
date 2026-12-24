package app.swipeclean.core.media

import android.app.PendingIntent

/** What the bin needs from the device, so it can be tested without one. */
interface PhotoLibrary {
    suspend fun images(): List<MediaItem>
    suspend fun trashed(): List<MediaItem>
    suspend fun trashRequest(ids: List<Long>, trashed: Boolean): PendingIntent
    suspend fun deleteRequest(ids: List<Long>): PendingIntent
}

/** The library and the trash, read at the same moment. */
data class Snapshot(val images: List<MediaItem>, val trashed: List<MediaItem>)
