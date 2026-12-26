package app.swipeclean.core.faces

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.swipeclean.core.media.MediaType
import app.swipeclean.core.media.decodeUpright
import app.swipeclean.core.media.mediaUri
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private const val CROP_PX = 192
private const val CROP_QUALITY = 75
/** A very small face needs its photo decoded larger, up to this. */
private const val LARGEST_LOOK_PX = 2560

/**
 * The square picture of one face, cut from its photo when it is shown: only where the face is
 * gets stored. With [keep] the cut is also cached, for the few that are seen on every visit.
 */
data class FaceCrop(
    val mediaId: Long,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    /** The face's width against the photo's longer side. */
    val size: Float,
    val keep: Boolean = false,
) {
    /** Says which face of which photo, and so stays good across rescans. */
    val name: String get() = "$mediaId-${listOf(left, top, right, bottom).joinToString("-") { (it * 10_000).roundToInt().toString() }}"
}

class FaceCropKeyer : Keyer<FaceCrop> {
    override fun key(data: FaceCrop, options: Options): String = "face:${data.name}"
}

class FaceCropFetcher(
    private val resolver: ContentResolver,
    private val cache: File,
    private val data: FaceCrop,
) : Fetcher {
    override suspend fun fetch(): FetchResult = withContext(Dispatchers.IO) {
        val saved = File(cache, "${data.name}.webp")
        val bitmap = BitmapFactory.decodeFile(saved.path) ?: decoding.withPermit { cut() }.also {
            if (data.keep) {
                // A cache that cannot be written only means cutting again next time.
                runCatching { save(it, saved) }
            }
        }
        ImageFetchResult(bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
    }

    /** Written aside first, so a half written picture is never read back. */
    private fun save(picture: Bitmap, file: File) {
        cache.mkdirs()
        val part = File.createTempFile("face", null, cache)
        part.outputStream().use { picture.compress(Bitmap.CompressFormat.WEBP_LOSSY, CROP_QUALITY, it) }
        if (!part.renameTo(file)) part.delete()
    }

    private fun cut(): Bitmap {
        val wanted = (CROP_PX / (data.size.coerceAtLeast(0.001f) * CROP_MARGIN)).roundToInt()
        val picture = resolver.decodeUpright(mediaUri(data.mediaId, MediaType.Image), wanted.coerceIn(NORMAL_LOOK_PX, LARGEST_LOOK_PX))
        val box = squareAround(
            data.left * picture.width,
            data.top * picture.height,
            data.right * picture.width,
            data.bottom * picture.height,
            picture.width,
            picture.height,
        )
        val square = Bitmap.createBitmap(picture, box.left, box.top, box.side, box.side)
        return Bitmap.createScaledBitmap(square, CROP_PX, CROP_PX, true)
    }

    class Factory(private val resolver: ContentResolver, private val cache: File) : Fetcher.Factory<FaceCrop> {
        override fun create(data: FaceCrop, options: Options, imageLoader: ImageLoader): Fetcher =
            FaceCropFetcher(resolver, cache, data)
    }

    private companion object {
        /** A screenful of faces would otherwise hold dozens of whole photos in memory at once. */
        val decoding = Semaphore(3)
    }
}
