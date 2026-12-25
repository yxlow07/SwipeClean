package app.swipeclean.core.search

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/** Reads Latin-script text in a picture, on the phone. */
class PageReader : AutoCloseable {
    private val recogniser = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /** Blocks, so not for the main thread. */
    fun read(picture: Bitmap): String = Tasks.await(recogniser.process(InputImage.fromBitmap(picture, 0))).text

    override fun close() = recogniser.close()
}
