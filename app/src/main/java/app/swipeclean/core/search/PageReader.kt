package app.swipeclean.core.search

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.ExecutionException

private const val SMALLEST_PX = 32

/** Reads Latin-script text in a picture, on the phone. */
class PageReader : AutoCloseable {
    private val recogniser = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /** Blocks, so not for the main thread. */
    fun read(picture: Bitmap): String =
        // ML Kit throws on anything smaller, and no words fit in one anyway.
        if (picture.width < SMALLEST_PX || picture.height < SMALLEST_PX) ""
        else try {
            Tasks.await(recogniser.process(InputImage.fromBitmap(picture, 0))).text
        } catch (e: ExecutionException) {
            // Only a picture it will not accept counts as having no text. Anything else, such as
            // the model failing to load, must not mark every photo as read.
            val cause = e.cause
            if (cause is MlKitException && cause.errorCode == MlKitException.INVALID_ARGUMENT) "" else throw e
        }

    override fun close() = recogniser.close()
}
