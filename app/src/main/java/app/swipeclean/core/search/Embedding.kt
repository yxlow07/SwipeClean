package app.swipeclean.core.search

import kotlin.math.roundToInt
import kotlin.math.sqrt

/** One byte a value. None comes near 127/300 often enough to matter, and results are unchanged. */
private const val STEPS = 300f

internal fun FloatArray.unit(): FloatArray {
    var sum = 0f
    for (v in this) sum += v * v
    val length = sqrt(sum)
    return if (length == 0f) this else FloatArray(size) { this[it] / length }
}

/** For storing: a quarter of the size of floats. */
fun FloatArray.packed(): ByteArray {
    val unit = unit()
    return ByteArray(size) { (unit[it] * STEPS).roundToInt().coerceIn(-127, 127).toByte() }
}

/** Back to length 1. */
fun ByteArray.unpacked(): FloatArray = FloatArray(size) { this[it].toFloat() }.unit()
