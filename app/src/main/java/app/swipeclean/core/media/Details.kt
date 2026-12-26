package app.swipeclean.core.media

import android.content.ContentResolver
import android.media.ExifInterface
import android.net.Uri
import android.provider.MediaStore
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

/** One line of what a file says about itself. */
data class Detail(val label: String, val value: String)

/** Everything worth showing about a photo or video. Lines the file does not have are left out. */
fun ContentResolver.details(item: MediaItem): List<Detail> = buildList {
    fun line(label: String, value: String?) {
        if (!value.isNullOrBlank()) add(Detail(label, value))
    }

    var width = 0
    var height = 0
    var name: String? = null
    var type: String? = null
    val columns = arrayOf(
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.WIDTH,
        MediaStore.MediaColumns.HEIGHT,
        MediaStore.MediaColumns.ORIENTATION,
    )
    runCatching {
        query(item.uri, columns, null, null, null)?.use {
            if (it.moveToFirst()) {
                name = it.getString(0)
                type = it.getString(1)
                val turned = it.getInt(4) % 180 != 0
                width = it.getInt(if (turned) 3 else 2)
                height = it.getInt(if (turned) 2 else 3)
            }
        }
    }
    line("Name", name)
    line("Taken", formatDateTime(item.takenAt))
    line("Changed", formatDateTime(item.modifiedAt * 1000))
    line("Type", type)
    line("Size", formatSize(item.sizeBytes))
    if (width > 0 && height > 0) line("Dimensions", dimensions(width, height))
    if (item.isVideo) {
        line("Length", formatDuration(item.durationMillis))
    } else {
        readExif(item.uri)?.let { exif ->
            line("Camera", camera(exif.getAttribute(ExifInterface.TAG_MAKE), exif.getAttribute(ExifInterface.TAG_MODEL)))
            line("Aperture", exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0).takeIf { it > 0 }?.let { "f/${short(it)}" })
            line("Shutter", formatShutter(exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0)))
            line("ISO", exif.getAttributeInt(ExifInterface.TAG_ISO_SPEED_RATINGS, 0).takeIf { it > 0 }?.toString())
            line("Focal length", exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0).takeIf { it > 0 }?.let { "${short(it)} mm" })
            val at = FloatArray(2)
            @Suppress("DEPRECATION")
            if (exif.getLatLong(at)) line("Coordinates", String.format(Locale.US, "%.5f, %.5f", at[0], at[1]))
        }
    }
}

/** Where a photo was taken is only in the original file, which needs its own permission. */
private fun ContentResolver.readExif(uri: Uri): ExifInterface? {
    fun read(from: Uri) = runCatching { openInputStream(from)?.use { ExifInterface(it) } }.getOrNull()
    return read(MediaStore.setRequireOriginal(uri)) ?: read(uri)
}

private fun formatDateTime(millis: Long): String? = if (millis <= 0) null else {
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
}

private fun dimensions(width: Int, height: Int): String {
    val megapixels = width.toLong() * height / 1_000_000.0
    val pixels = "$width × $height"
    return if (megapixels < 0.1) pixels else "$pixels (${short(megapixels)} MP)"
}

/** "Canon" and "Canon EOS R6" say the maker once. */
internal fun camera(make: String?, model: String?): String? {
    val maker = make?.trim().orEmpty()
    val name = model?.trim().orEmpty()
    return when {
        name.startsWith(maker, ignoreCase = true) -> name
        else -> "$maker $name".trim()
    }.ifEmpty { null }
}

/** Seconds as cameras write them: 1/125 s, or 2 s. */
internal fun formatShutter(seconds: Double): String? = when {
    seconds <= 0 -> null
    seconds < 0.5 -> "1/${(1 / seconds).roundToInt()} s"
    else -> "${short(seconds)} s"
}

/** At most one decimal, and none when it would be zero. */
private fun short(value: Double): String = String.format(Locale.US, "%.1f", value).removeSuffix(".0")
