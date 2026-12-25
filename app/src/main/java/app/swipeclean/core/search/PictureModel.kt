package app.swipeclean.core.search

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import java.io.FileInputStream
import java.nio.FloatBuffer
import java.nio.channels.FileChannel

private const val SIDE = 256

/** A model from the assets, read straight from the APK without copying it into memory first. */
fun openModel(context: Context, name: String): OrtSession {
    val bytes = context.assets.openFd(name).use { fd ->
        FileInputStream(fd.fileDescriptor).channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.length)
    }
    return OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(4)
        OrtEnvironment.getEnvironment().createSession(bytes, options)
    }
}

/** MobileCLIP's picture half. Its numbers can be compared with those of the words typed. */
class PictureModel(context: Context) : AutoCloseable {
    private val session = openModel(context, "search_image.onnx")

    /** The whole picture is squashed to a square: cropping loses the ends of tall screenshots. */
    fun embed(picture: Bitmap): FloatArray {
        val soft = if (picture.config == Bitmap.Config.ARGB_8888) picture else picture.copy(Bitmap.Config.ARGB_8888, false)
        val pixels = IntArray(SIDE * SIDE)
        Bitmap.createScaledBitmap(soft, SIDE, SIDE, true).getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE)
        val input = FloatArray(3 * pixels.size)
        for (i in pixels.indices) {
            val p = pixels[i]
            input[i] = (p shr 16 and 0xFF) / 255f
            input[pixels.size + i] = (p shr 8 and 0xFF) / 255f
            input[2 * pixels.size + i] = (p and 0xFF) / 255f
        }
        val shape = longArrayOf(1, 3, SIDE.toLong(), SIDE.toLong())
        return OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), FloatBuffer.wrap(input), shape).use { tensor ->
            session.run(mapOf("pixel_values" to tensor)).use { result ->
                @Suppress("UNCHECKED_CAST")
                (result[0].value as Array<FloatArray>)[0]
            }
        }
    }

    override fun close() = session.close()
}
