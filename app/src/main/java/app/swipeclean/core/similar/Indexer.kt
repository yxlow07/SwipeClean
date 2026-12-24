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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val MODEL = "mobilenet_v3_small.tflite"
private const val BATCH = 16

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

    /** Indexes whatever in [photos] is new or changed. Does nothing while already running. */
    fun start(photos: List<MediaItem>) {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.Default) {
            val known = dao.observeAll().first().associate { it.mediaId to it.modifiedAt }
            val todo = photos.filter { known[it.id] != it.modifiedAt }
            if (todo.isEmpty()) return@launch
            try {
                createEmbedder().use { embedder -> index(todo, embedder) }
            } finally {
                running.value = null
            }
        }
    }

    private suspend fun index(todo: List<MediaItem>, embedder: ImageEmbedder) {
        var done = 0
        running.value = Progress(done, todo.size)
        for (batch in todo.chunked(BATCH)) {
            // Thumbnails load in parallel; the model is not thread safe, so it runs in turn.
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
        return Features(
            mediaId = photo.id,
            modifiedAt = photo.modifiedAt,
            hash = differenceHash(bitmap.grey(9, 8)),
            sharpness = sharpness(bitmap.grey(192, 192), 192, 192),
            embedding = embedding,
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

    private fun Bitmap.grey(width: Int, height: Int): IntArray {
        val small = Bitmap.createScaledBitmap(this, width, height, true)
        val pixels = IntArray(width * height)
        small.getPixels(pixels, 0, width, 0, 0, width, height)
        for (i in pixels.indices) {
            val p = pixels[i]
            pixels[i] = ((p shr 16 and 0xFF) * 299 + (p shr 8 and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
        }
        return pixels
    }
}
