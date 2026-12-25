package app.swipeclean.core.similar

/*
 * Cheap measurements on a small grey image. Pixels are brightness values, row by row.
 */

/** Difference hash of a 9x8 image: one bit per neighbouring pair, saying which is brighter. */
fun differenceHash(grey: IntArray): Long {
    require(grey.size == 72)
    var hash = 0L
    var bit = 0
    for (y in 0 until 8) {
        for (x in 0 until 8) {
            if (grey[y * 9 + x] > grey[y * 9 + x + 1]) hash = hash or (1L shl bit)
            bit++
        }
    }
    return hash
}

/** Variance of the Laplacian: high when there are crisp edges, low when the photo is blurred. */
fun sharpness(grey: IntArray, width: Int, height: Int): Float {
    var sum = 0.0
    var squares = 0.0
    var count = 0
    for (y in 1 until height - 1) {
        for (x in 1 until width - 1) {
            val i = y * width + x
            val laplacian = grey[i - 1] + grey[i + 1] + grey[i - width] + grey[i + width] - 4 * grey[i]
            sum += laplacian
            squares += laplacian.toDouble() * laplacian
            count++
        }
    }
    if (count == 0) return 0f
    val mean = sum / count
    return (squares / count - mean * mean).toFloat()
}

/**
 * True when most of the image is one shade, as in screenshots, chats and documents. The
 * embedding sees their shared layout rather than what they say.
 */
fun isFlat(grey: IntArray): Boolean {
    val counts = IntArray(32)
    for (value in grey) counts[value / 8]++
    val commonest = (0 until 32).maxOf { counts[it] + (counts.getOrNull(it + 1) ?: 0) }
    return commonest > grey.size * FLAT_SHARE
}

private const val FLAT_SHARE = 0.55

/**
 * Mean brightness difference between two equally sized grey images, 0 to 255. It stops once
 * the mean is sure to pass [limit], and then returns something above it.
 */
fun difference(a: ByteArray, b: ByteArray, limit: Float = 255f): Float {
    if (a.size != b.size || a.isEmpty()) return 255f
    val most = (limit * a.size).toInt()
    var total = 0
    for (i in a.indices) {
        total += kotlin.math.abs((a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF))
        if (total > most) break
    }
    return total.toFloat() / a.size
}

/** Mean difference between two signed colour signatures. */
fun colourDistance(a: ByteArray, b: ByteArray): Float {
    if (a.size != b.size || a.isEmpty()) return 0f
    var total = 0
    for (i in a.indices) total += kotlin.math.abs(a[i] - b[i])
    return total.toFloat() / a.size
}
