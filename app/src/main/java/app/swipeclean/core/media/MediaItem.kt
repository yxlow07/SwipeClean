package app.swipeclean.core.media

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

/** Video and GIF handling can be added as new types without changing callers. */
enum class MediaType { Image }

data class MediaItem(
    val id: Long,
    val bucketId: Long,
    val bucketName: String,
    val sizeBytes: Long,
    /** When the photo was taken, or when the file was last changed if it does not say. Milliseconds. */
    val takenAt: Long,
    /** Seconds. Changes when the file changes, so it keys cached analysis. */
    val modifiedAt: Long,
    val type: MediaType = MediaType.Image,
) {
    val uri: Uri get() = mediaUri(id)
}

fun mediaUri(id: Long): Uri =
    ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL), id)
