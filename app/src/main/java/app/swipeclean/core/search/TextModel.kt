package app.swipeclean.core.search

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import android.content.Context
import java.nio.LongBuffer

/** MobileCLIP's word half. */
class TextModel(context: Context) : AutoCloseable {
    private val tokenizer = Tokenizer(context.assets.open("search_merges.txt").bufferedReader().use { it.readLines() })
    private val session = openModel(context, "search_text.onnx")

    fun embed(text: String): FloatArray {
        val tokens = tokenizer.encode(text)
        val shape = longArrayOf(1, tokens.size.toLong())
        val result = OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), LongBuffer.wrap(tokens), shape).use { input ->
            session.run(mapOf("input_ids" to input)).use {
                @Suppress("UNCHECKED_CAST")
                (it[0].value as Array<FloatArray>)[0]
            }
        }
        return result.unit()
    }

    override fun close() = session.close()
}
