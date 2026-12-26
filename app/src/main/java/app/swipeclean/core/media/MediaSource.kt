package app.swipeclean.core.media

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.ContentValues
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

// Photos and videos together. Requests need each one's own collection, see [uris].
private val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
private const val PHOTOS_AND_VIDEOS =
    "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE}, ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO})"

/** Liked photos are moved here, where every gallery app can see them. */
const val LIKED_ALBUM = "SwipeClean Liked"
private const val CAMERA = "DCIM/Camera/"

private val projection = arrayOf(
    MediaColumns._ID,
    MediaColumns.BUCKET_ID,
    MediaColumns.BUCKET_DISPLAY_NAME,
    MediaColumns.SIZE,
    MediaColumns.DATE_TAKEN,
    MediaColumns.DATE_MODIFIED,
    MediaStore.Files.FileColumns.MEDIA_TYPE,
    MediaColumns.DURATION,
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
        // Changes are announced on the photo and video collections, not on the combined one.
        resolver.registerContentObserver(MediaStore.AUTHORITY_URI, true, observer)
        trySend(Unit)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }.conflate()

    override suspend fun trashRequest(ids: List<Long>, trashed: Boolean): PendingIntent =
        MediaStore.createTrashRequest(resolver, uris(ids).values, trashed)

    override suspend fun deleteRequest(ids: List<Long>): PendingIntent =
        MediaStore.createDeleteRequest(resolver, uris(ids).values)

    /** Android's permission to change these, asked for before [moveToLiked]. */
    suspend fun writeRequest(ids: List<Long>): PendingIntent =
        MediaStore.createWriteRequest(resolver, uris(ids).values)

    /** The address of each in its own collection, which is what requests accept. */
    private suspend fun uris(ids: List<Long>): Map<Long, Uri> = withContext(Dispatchers.IO) {
        val args = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaColumns._ID} IN (${ids.joinToString(",")})")
        }
        val columns = arrayOf(MediaColumns._ID, MediaStore.Files.FileColumns.MEDIA_TYPE)
        val cursor = resolver.query(collection, columns, args, null) ?: throw MediaUnavailableException()
        cursor.use {
            buildMap { while (it.moveToNext()) put(it.getLong(0), mediaUri(it.getLong(0), typeOf(it.getInt(1)))) }
        }
    }

    private fun typeOf(mediaType: Int): MediaType =
        if (mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) MediaType.Video else MediaType.Image

    /** Moves photos into the liked folder and returns the ones that moved. */
    suspend fun moveToLiked(ids: List<Long>): List<Long> = withContext(Dispatchers.IO) {
        uris(ids).filter { (_, uri) -> moveFile(uri, "Pictures/$LIKED_ALBUM/") }.keys.toList()
    }

    /** The folder each is in now, to put it back in later. */
    suspend fun folders(ids: List<Long>): Map<Long, String> = withContext(Dispatchers.IO) {
        uris(ids).mapNotNull { (id, uri) ->
            resolver.query(uri, arrayOf(MediaColumns.RELATIVE_PATH), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0)?.let { folder -> id to folder } else null
            }
        }.toMap()
    }

    /**
     * Moves photos out of the liked folder, each back where [from] says it was, or to the
     * camera's folder when that is not known or Android will not take it there.
     */
    suspend fun moveBack(ids: List<Long>, from: Map<Long, String>): List<Long> = withContext(Dispatchers.IO) {
        uris(ids).filter { (id, uri) -> from[id]?.let { moveFile(uri, it) } == true || moveFile(uri, CAMERA) }.keys.toList()
    }

    private fun moveFile(uri: Uri, folder: String): Boolean {
        val values = ContentValues().apply { put(MediaColumns.RELATIVE_PATH, folder) }
        return runCatching { resolver.update(uri, values, null, null) > 0 }.getOrDefault(false)
    }

    private suspend fun query(trashMatch: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        val args = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, trashMatch)
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, PHOTOS_AND_VIDEOS)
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
                    type = typeOf(cursor.getInt(6)),
                    durationMillis = cursor.getLong(7),
                ),
            )
        }
    }
}
