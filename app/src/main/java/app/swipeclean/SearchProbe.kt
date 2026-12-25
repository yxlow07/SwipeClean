package app.swipeclean

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.app.Activity
import android.app.Application
import android.content.ContentUris
import android.os.Bundle
import android.view.WindowManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Debug
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.android.gms.tasks.Tasks
import java.io.FileInputStream
import java.nio.FloatBuffer
import java.nio.channels.FileChannel
import kotlin.concurrent.thread

/** Throwaway: times the search models on real photos. Reads only, and logs only numbers. */
fun searchProbe(context: Context) = thread {
    // A screen that sleeps would push the app to the slow cores and spoil the timings.
    (context as Application).registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(a: Activity) = a.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        override fun onActivityCreated(a: Activity, b: Bundle?) {}
        override fun onActivityStarted(a: Activity) {}
        override fun onActivityPaused(a: Activity) {}
        override fun onActivityStopped(a: Activity) {}
        override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
        override fun onActivityDestroyed(a: Activity) {}
    })
    fun say(text: String) = Log.i("SearchProbe", text)
    runCatching {
        Thread.sleep(3000)
        val resolver = context.contentResolver
        val uris = resolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Images.Media._ID),
            null, null, "${MediaStore.Images.Media.DATE_TAKEN} DESC",
        )!!.use { cursor ->
            val all = ArrayList<Long>()
            while (cursor.moveToNext()) all += cursor.getLong(0)
            // Spread over the whole library, not only the newest.
            (0 until minOf(COUNT, all.size)).map { ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, all[it * all.size / minOf(COUNT, all.size)]) }
        }
        say("photos=${uris.size}")
        val env = OrtEnvironment.getEnvironment()
        for (name in context.assets.list("probe").orEmpty()) {
            val started = SystemClock.elapsedRealtime()
            val model = context.assets.openFd("probe/$name").use { fd ->
                FileInputStream(fd.fileDescriptor).channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.length)
            }
            val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(4) }
            env.createSession(model, options).use { session ->
                say("$name load=${SystemClock.elapsedRealtime() - started}ms")
                if (name.startsWith("text")) {
                    val length = if (name.contains("sig")) 64 else 77
                    val ids = java.nio.LongBuffer.wrap(LongArray(length) { 320L })
                    OnnxTensor.createTensor(env, ids, longArrayOf(1, length.toLong())).use { input ->
                        val at = SystemClock.elapsedRealtime()
                        repeat(5) { session.run(mapOf("input_ids" to input)).close() }
                        say("$name query=${(SystemClock.elapsedRealtime() - at) / 5}ms")
                    }
                } else {
                    val side = if (name.contains("sig")) 224 else 256
                    var decode = 0L
                    var run = 0L
                    var done = 0
                    var windowRun = 0L
                    for (uri in uris) {
                        var at = SystemClock.elapsedRealtime()
                        val thumb = runCatching { resolver.loadThumbnail(uri, Size(384, 384), null) }.getOrNull() ?: continue
                        val input = square(thumb, side)
                        decode += SystemClock.elapsedRealtime() - at
                        at = SystemClock.elapsedRealtime()
                        OnnxTensor.createTensor(env, input, longArrayOf(1, 3, side.toLong(), side.toLong())).use {
                            session.run(mapOf("pixel_values" to it)).close()
                        }
                        val took = SystemClock.elapsedRealtime() - at
                        run += took
                        windowRun += took
                        if (++done % 50 == 0) {
                            say("$name done=$done decode=${decode / done}ms model=${run / done}ms last50=${windowRun / 50}ms mem=${Debug.getPss() / 1024}MB")
                            windowRun = 0
                        }
                        // Only the first model needs the long run that shows the phone warming up.
                        if (done >= if (name == LONG_RUN) COUNT else 50) break
                    }
                }
            }
        }
        val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        var spent = 0L
        var done = 0
        var withText = 0
        for (uri in uris) {
            val at = SystemClock.elapsedRealtime()
            val bitmap = runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val long = maxOf(info.size.width, info.size.height)
                    if (long > TEXT_PX) decoder.setTargetSize(info.size.width * TEXT_PX / long, info.size.height * TEXT_PX / long)
                }
            }.getOrNull() ?: continue
            if (Tasks.await(reader.process(InputImage.fromBitmap(bitmap, 0))).text.isNotBlank()) withText++
            spent += SystemClock.elapsedRealtime() - at
            if (++done % 50 == 0) say("text done=$done each=${spent / done}ms withText=$withText mem=${Debug.getPss() / 1024}MB")
        }
        say("finished")
    }.onFailure { say("failed: ${it.javaClass.simpleName} ${it.message?.take(160)}") }
}

private const val COUNT = 400
private const val TEXT_PX = 1600
private const val LONG_RUN = "vision_a_sig8.onnx"

private fun square(source: Bitmap, side: Int): FloatBuffer {
    val soft = if (source.config == Bitmap.Config.ARGB_8888) source else source.copy(Bitmap.Config.ARGB_8888, false)
    val scale = side.toFloat() / minOf(soft.width, soft.height)
    val wide = maxOf(side, Math.round(soft.width * scale))
    val high = maxOf(side, Math.round(soft.height * scale))
    val scaled = Bitmap.createScaledBitmap(soft, wide, high, true)
    val pixels = IntArray(side * side)
    scaled.getPixels(pixels, 0, side, (wide - side) / 2, (high - side) / 2, side, side)
    val out = FloatArray(3 * side * side)
    for (i in pixels.indices) {
        val p = pixels[i]
        out[i] = (p shr 16 and 0xFF) / 255f
        out[side * side + i] = (p shr 8 and 0xFF) / 255f
        out[2 * side * side + i] = (p and 0xFF) / 255f
    }
    return FloatBuffer.wrap(out)
}
