package app.swipeclean

import app.swipeclean.core.data.Features
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.similar.byBlur
import app.swipeclean.core.similar.bySimilarity
import app.swipeclean.core.similar.differenceHash
import app.swipeclean.core.similar.groupSimilar
import app.swipeclean.core.similar.sharpness
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SimilarityTest {
    private fun photo(id: Long, size: Long = 100) = MediaItem(id, 1, "A", size, takenAt = id, modifiedAt = 0)

    /** A vector at an angle, so the cosine between two is the cosine of their difference. */
    private fun features(id: Long, degrees: Int, sharp: Float = 1f, hash: Long = id * 0x1111111111L) = id to Features(
        id, 0, hash, sharp,
        byteArrayOf((100 * cos(Math.toRadians(degrees.toDouble()))).toInt().toByte(), (100 * sin(Math.toRadians(degrees.toDouble()))).toInt().toByte()),
    )

    @Test
    fun alikePhotosAreGroupedAndTheSharpestIsKept() {
        val photos = listOf(photo(1), photo(2), photo(3))
        val groups = groupSimilar(photos, mapOf(features(1, 0, 5f), features(2, 10, 9f), features(3, 90)))
        assertEquals(listOf(1L, 2L), groups.single().photos.map { it.id })
        assertEquals(2L, groups.single().best.id)
        assertEquals(listOf(1L), groups.single().extras.map { it.id })
    }

    @Test
    fun aChainOfSmallStepsDoesNotJoinDifferentPhotos() {
        // Each is close to its neighbour, but the third is far from the first.
        val groups = groupSimilar(listOf(photo(1), photo(2), photo(3)), mapOf(features(1, 0), features(2, 30), features(3, 60)))
        assertEquals(listOf(1L, 2L), groups.single().photos.map { it.id })
    }

    @Test
    fun sortingPutsGroupsFirstAndBlurriestFirst() {
        val photos = listOf(photo(1), photo(2), photo(3))
        val features = mapOf(features(1, 0, 5f), features(2, 90, 1f), features(3, 5, 9f))
        assertEquals(listOf(1L, 3L, 2L), photos.bySimilarity(features).map { it.id })
        assertEquals(listOf(2L, 1L, 3L), photos.byBlur(features).map { it.id })
    }

    @Test
    fun measures() {
        val falling = IntArray(72) { 8 - it % 9 }
        assertEquals(-1L, differenceHash(falling))
        assertEquals(0L, differenceHash(IntArray(72)))
        val checks = IntArray(100) { if ((it + it / 10) % 2 == 0) 0 else 255 }
        assertTrue(sharpness(checks, 10, 10) > sharpness(IntArray(100) { 128 }, 10, 10))
    }
}
