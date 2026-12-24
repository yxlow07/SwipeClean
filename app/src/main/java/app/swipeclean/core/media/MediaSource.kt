package app.swipeclean.core.media

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.ContentValues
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

/** Liked photos are moved here, where every gallery app can see them. */
const val LIKED_ALBUM = "SwipeClean Liked"

private val projection = arrayOf(
    MediaColumns._ID,
    MediaColumns.BUCKET_ID,
    MediaColumns.BUCKET_DISPLAY_NAME,
    MediaColumns.SIZE,
    MediaColumns.DATE_TAKEN,
    MediaColumns.DATE_MODIFIED,
)

class MediaUnavailableException : RuntimeException("Android could not read the photo library")

/** All reads and writes of the device's photos go through here. */
class MediaSource(private val resolver: ContentResolver) : PhotoLibrary {

    /** Every photo that is not in the trash, newest first. */
    override suspend fun images(): List<MediaItem> = query(MediaStore.MATCH_EXCLUDE)

    /** Photos in the system trash, including ones other apps put there. */
    override suspend fun trashed(): List<MediaItem> = query(MediaStore.MATCH_ONLY)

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

    override fun trashRequest(ids: List<Long>, trashed: Boolean): PendingIntent =
        MediaStore.createTrashRequest(resolver, ids.map(::mediaUri), trashed)

    override fun deleteRequest(ids: List<Long>): PendingIntent =
        MediaStore.createDeleteRequest(resolver, ids.map(::mediaUri))

    /** Android's permission to change these photos, asked for before [moveToLiked]. */
    fun writeRequest(ids: List<Long>): PendingIntent =
        MediaStore.createWriteRequest(resolver, ids.map(::mediaUri))

    /** Moves photos into the liked folder and returns the ones that moved. */
    suspend fun moveToLiked(ids: List<Long>): List<Long> = withContext(Dispatchers.IO) {
        val folder = ContentValues().apply { put(MediaColumns.RELATIVE_PATH, "Pictures/$LIKED_ALBUM/") }
        ids.filter { id -> runCatching { resolver.update(mediaUri(id), folder, null, null) > 0 }.getOrDefault(false) }
    }

    private suspend fun query(trashMatch: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        val args = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, trashMatch)
            putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "${MediaColumns.DATE_MODIFIED} DESC")
        }
        // A null cursor means the query failed. It must never be read as "no photos".
        val cursor = resolver.query(collection, projection, args, null)
            ?: throw MediaUnavailableException()
        cursor.use(::read)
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
                    modifiedAt = cursor.getLong(5),
                ),
            )
        }
    }
}
