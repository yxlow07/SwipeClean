package app.swipeclean.core.media

import android.app.PendingIntent
import android.content.ContentResolver
import android.database.ContentObserver
import android.database.Cursor
import android.os.Bundle
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

private val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

private val projection = arrayOf(
    MediaColumns._ID,
    MediaColumns.BUCKET_ID,
    MediaColumns.BUCKET_DISPLAY_NAME,
    MediaColumns.SIZE,
    MediaColumns.DATE_TAKEN,
    MediaColumns.DATE_ADDED,
    MediaColumns.DATE_MODIFIED,
)

/** All reads and writes of the device's photos go through here. */
class MediaSource(private val resolver: ContentResolver) {

    /** Every photo that is not in the trash, newest first. */
    suspend fun images(): List<MediaItem> = query(MediaStore.MATCH_EXCLUDE)

    /** Photos in the system trash, including ones other apps put there. */
    suspend fun trashed(): List<MediaItem> = query(MediaStore.MATCH_ONLY)

    /** Emits once on collection and again whenever the photo library changes. */
    fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        resolver.registerContentObserver(collection, true, observer)
        trySend(Unit)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }.conflate()

    fun trashRequest(ids: List<Long>, trashed: Boolean): PendingIntent =
        MediaStore.createTrashRequest(resolver, ids.map(::mediaUri), trashed)

    fun deleteRequest(ids: List<Long>): PendingIntent =
        MediaStore.createDeleteRequest(resolver, ids.map(::mediaUri))

    private suspend fun query(trashMatch: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        val args = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, trashMatch)
            putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "${MediaColumns.DATE_ADDED} DESC")
        }
        resolver.query(collection, projection, args, null)?.use(::read).orEmpty()
    }

    private fun read(cursor: Cursor): List<MediaItem> = buildList(cursor.count) {
        while (cursor.moveToNext()) {
            val taken = cursor.getLong(4)
            add(
                MediaItem(
                    id = cursor.getLong(0),
                    bucketId = cursor.getLong(1),
                    bucketName = cursor.getString(2) ?: "Internal storage",
                    sizeBytes = cursor.getLong(3),
                    takenAt = if (taken > 0) taken else cursor.getLong(5) * 1000,
                    modifiedAt = cursor.getLong(6),
                ),
            )
        }
    }
}
