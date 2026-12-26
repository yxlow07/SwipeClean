package app.swipeclean.core.similar

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.util.Size
import app.swipeclean.core.data.Features
import app.swipeclean.core.data.FeaturesDao
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.THUMBNAIL_PX
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.imageembedder.ImageEmbedder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

private const val MODEL = "mobilenet_v3_small.tflite"
private const val BATCH = 16
private const val COLOUR_CELLS = 4

data class Progress(val done: Int, val total: Int)

/**
 * Looks at each photo once and remembers what it found. Results are saved batch by batch,
 * so an interrupted run carries on where it stopped.
 */
class Indexer(
    private val context: Context,
    private val dao: FeaturesDao,
    private val scope: CoroutineScope,
) {
    private val resolver: ContentResolver = context.contentResolver
    private val running = MutableStateFlow<Progress?>(null)
    /** Null when there is nothing left to do. */
    val progress: StateFlow<Progress?> = running
    private var job: Job? = null
    /** Photos a finished run could not look at, so nothing waits for them for ever. */
    val failed: MutableSet<Long> = ConcurrentHashMap.newKeySet()
    /** The photos the current run was asked to cover. */
    private var requested = emptySet<Long>()

    /** Waits for the run to end. What it had saved stays saved. */
    suspend fun stop() {
        job?.cancelAndJoin()
        running.value = null
    }

    /**
     * Indexes whatever in [photos] is new or changed. A run that does not cover them all is
     * replaced; its finished batches are already saved.
     */
    fun start(photos: List<MediaItem>) {
        val ids = photos.mapTo(HashSet()) { it.id }
        val previous = job
        if (previous?.isActive == true && requested.containsAll(ids)) return
        requested = ids
        job = scope.launch(Dispatchers.Default) {
            previous?.cancelAndJoin()
            val known = dao.stamps().associate { it.mediaId to it.modifiedAt }
            val todo = photos.filter { known[it.id] != it.modifiedAt }
            if (todo.isEmpty()) return@launch
            running.value = Progress(0, todo.size)
            try {
                createEmbedder().use { embedder -> index(todo, embedder) }
            } finally {
                // A run that was replaced has not failed; its successor carries on.
                if (isActive) {
                    val saved = dao.stamps().mapTo(HashSet()) { it.mediaId }
                    failed += todo.map { it.id }.filter { it !in saved }
                }
                running.value = null
            }
        }
    }

    private suspend fun index(todo: List<MediaItem>, embedder: ImageEmbedder) {
        var done = 0
        running.value = Progress(done, todo.size)
        for (batch in todo.chunked(BATCH)) {
            // Thumbnails load in parallel; the model is not thread safe, so it runs in turn.
            currentCoroutineContext().ensureActive()
            val thumbnails = coroutineScope { batch.map { async(Dispatchers.IO) { it to load(it) } }.awaitAll() }
            dao.upsert(thumbnails.mapNotNull { (photo, bitmap) -> bitmap?.let { analyse(photo, it, embedder) } })
            done += batch.size
            running.value = Progress(done, todo.size)
        }
    }

    /** A photo that cannot be read is skipped, and tried again next time. */
    private fun load(photo: MediaItem): Bitmap? = runCatching {
        val bitmap = resolver.loadThumbnail(photo.uri, Size(THUMBNAIL_PX, THUMBNAIL_PX), null)
        if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false)
    }.getOrNull()

    private fun analyse(photo: MediaItem, bitmap: Bitmap, embedder: ImageEmbedder): Features {
        val embedding = embedder.embed(BitmapImageBuilder(bitmap).build())
            .embeddingResult().embeddings().first().quantizedEmbedding()
        val small = bitmap.averagedGrey(64)
        return Features(
            mediaId = photo.id,
            modifiedAt = photo.modifiedAt,
            hash = differenceHash(bitmap.grey(9, 8)),
            sharpness = sharpness(bitmap.grey(192, 192), 192, 192),
            embedding = embedding,
            flat = if (isFlat(small)) ByteArray(small.size) { small[it].toByte() } else ByteArray(0),
            colour = bitmap.colourGrid(COLOUR_CELLS),
        )
    }

    private fun createEmbedder(): ImageEmbedder = ImageEmbedder.createFromOptions(
        context,
        ImageEmbedder.ImageEmbedderOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).build())
            .setL2Normalize(true)
            .setQuantize(true)
            .build(),
    )

    /**
     * Blue-difference and red-difference of each cell's mean colour. Making a photo lighter
     * or darker changes these very little.
     */
    private fun Bitmap.colourGrid(side: Int): ByteArray {
        val pixels = IntArray(width * height)
        getPixels(pixels, 0, width, 0, 0, width, height)
        val red = LongArray(side * side)
        val green = LongArray(side * side)
        val blue = LongArray(side * side)
        val counts = IntArray(side * side)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val cell = y * side / height * side + x * side / width
                val p = pixels[y * width + x]
                red[cell] += (p shr 16 and 0xFF).toLong()
                green[cell] += (p shr 8 and 0xFF).toLong()
                blue[cell] += (p and 0xFF).toLong()
                counts[cell]++
            }
        }
        return ByteArray(side * side * 2) { i ->
            val cell = i / 2
            val count = counts[cell].coerceAtLeast(1)
            val r = (red[cell] / count).toInt()
            val g = (green[cell] / count).toInt()
            val b = (blue[cell] / count).toInt()
            val luma = (r * 299 + g * 587 + b * 114) / 1000
            (((if (i % 2 == 0) b else r) - luma) / 2).toByte()
        }
    }

    /** Each cell is the mean of its pixels, so the same picture at two sizes comes out alike. */
    private fun Bitmap.averagedGrey(side: Int): IntArray {
        val pixels = IntArray(width * height)
        getPixels(pixels, 0, width, 0, 0, width, height)
        val sums = IntArray(side * side)
        val counts = IntArray(side * side)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val cell = y * side / height * side + x * side / width
                sums[cell] += brightness(pixels[y * width + x])
                counts[cell]++
            }
        }
        return IntArray(side * side) { if (counts[it] == 0) 0 else sums[it] / counts[it] }
    }

    private fun brightness(p: Int): Int = ((p shr 16 and 0xFF) * 299 + (p shr 8 and 0xFF) * 587 + (p and 0xFF) * 114) / 1000

    private fun Bitmap.grey(width: Int, height: Int): IntArray {
        val small = Bitmap.createScaledBitmap(this, width, height, true)
        val pixels = IntArray(width * height)
        small.getPixels(pixels, 0, width, 0, 0, width, height)
        for (i in pixels.indices) pixels[i] = brightness(pixels[i])
        return pixels
    }
}
