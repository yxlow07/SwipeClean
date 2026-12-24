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
