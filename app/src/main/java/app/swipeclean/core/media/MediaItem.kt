package app.swipeclean.core.media

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

/** GIF handling and others can be added as new types without changing callers. */
enum class MediaType { Image, Video }

data class MediaItem(
    val id: Long,
    val bucketId: Long,
    val bucketName: String,
    val sizeBytes: Long,
    /** When it was taken, or when the file was last changed if it does not say. Milliseconds. */
    val takenAt: Long,
    /** Seconds. Changes when the file changes, so it keys cached analysis. */
    val modifiedAt: Long,
    val type: MediaType = MediaType.Image,
    /** Zero for still pictures. */
    val durationMillis: Long = 0,
) {
    val uri: Uri get() = mediaUri(id, type)
    val isVideo: Boolean get() = type == MediaType.Video
}

fun mediaUri(id: Long, type: MediaType): Uri {
    val collection = when (type) {
        MediaType.Image -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        MediaType.Video -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    }
    return ContentUris.withAppendedId(collection, id)
}

/** Seconds as 0:07, 12:30 or 1:02:03. */
fun formatDuration(millis: Long): String {
    val total = millis / 1000
    val hours = total / 3600
    val minutes = total / 60 % 60
    val seconds = (total % 60).toString().padStart(2, '0')
    return if (hours == 0L) "$minutes:$seconds" else "$hours:${minutes.toString().padStart(2, '0')}:$seconds"
}
