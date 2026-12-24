package app.swipeclean

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.swipeclean.core.data.AppDatabase
import app.swipeclean.core.data.BinEntry
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.imageembedder.ImageEmbedder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Proves the two libraries with native code actually work on the device. */
@RunWith(AndroidJUnit4::class)
class DependencySmokeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun databaseRoundTrip() = runBlocking {
        val db = AppDatabase.open(context)
        db.bin().upsert(listOf(BinEntry(mediaId = -1, sizeBytes = 10, takenAt = 0, stagedAt = 1)))
        db.bin().markTrashed(listOf(-1), at = 2)
        assertEquals(2L, db.bin().all().single { it.mediaId == -1L }.trashedAt)
        db.bin().remove(listOf(-1))
        db.close()
    }

    @Test
    fun imageEmbedderProducesAVector() {
        val options = ImageEmbedder.ImageEmbedderOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("mobilenet_v3_small.tflite").build())
            .setL2Normalize(true)
            .setQuantize(true)
            .build()
        ImageEmbedder.createFromOptions(context, options).use { embedder ->
            val bitmap = Bitmap.createBitmap(224, 224, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.RED)
            val result = embedder.embed(BitmapImageBuilder(bitmap).build())
            val vector = result.embeddingResult().embeddings().first().quantizedEmbedding()
            assertTrue(vector.size >= 512)
        }
    }
}
