package app.swipeclean

import org.junit.Assert.assertNull
import app.swipeclean.core.search.speed
import app.swipeclean.core.search.photosPerSecond
import app.swipeclean.core.data.Stamp
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.MediaType
import app.swipeclean.core.search.inBatches
import app.swipeclean.core.search.packed
import app.swipeclean.core.search.pending
import app.swipeclean.core.search.unpacked
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchIndexTest {
    private fun photo(id: Long, modifiedAt: Long = 1, type: MediaType = MediaType.Image) =
        MediaItem(id, 1, "A", 1, 0, modifiedAt, type)

    @Test
    fun onlyNewAndChangedPicturesAreLookedAt() {
        val photos = listOf(photo(1), photo(2, modifiedAt = 5), photo(3), photo(4, type = MediaType.Video))
        val known = listOf(Stamp(1, 1), Stamp(2, 4))
        assertEquals(listOf(2L, 3L), pending(photos, known).map { it.id })
    }

    @Test
    fun aStoppedRunKeepsWhatItSavedAndCarriesOn() = runTest {
        val photos = (1L..40L).map { photo(it) }
        val saved = mutableListOf<Long>()
        var worked = 0
        suspend fun run(stopAt: Int) = inBatches(
            pending(photos, saved.map { Stamp(it, 1) }),
            onProgress = { _, _ -> },
            work = { if (++worked == stopAt) throw CancellationException(); it.id },
            save = { saved += it },
        )
        runCatching { run(stopAt = 20) }
        assertEquals(16, saved.size)
        run(stopAt = -1)
        assertEquals((1L..40L).toList(), saved)
        // The first 19, then only the 24 that had not been saved.
        assertEquals(20 + 24, worked)
    }

    @Test
    fun aStoredEmbeddingPointsTheSameWay() {
        val original = FloatArray(512) { (it % 7 - 3).toFloat() }
        val length = sqrt(original.map { it * it }.sum())
        val back = original.packed().unpacked()
        val cosine = original.indices.sumOf { (original[it] / length * back[it]).toDouble() }
        assertTrue("cosine $cosine", cosine > 0.998)
    }

    @Test
    fun speedIsPhotosOverSeconds() {
        assertEquals("4.0 photos/s", speed(photosPerSecond(32, 8_000)!!))
        assertNull(photosPerSecond(0, 8_000))
    }
}
