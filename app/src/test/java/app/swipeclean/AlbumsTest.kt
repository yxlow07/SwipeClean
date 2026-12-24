package app.swipeclean

import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.SortOrder
import app.swipeclean.core.media.albumsOf
import app.swipeclean.core.media.formatSize
import app.swipeclean.core.media.sorted
import org.junit.Assert.assertEquals
import org.junit.Test

class AlbumsTest {
    private fun photo(id: Long, bucket: Long, size: Long, takenAt: Long) =
        MediaItem(id, bucket, "Album $bucket", size, takenAt, modifiedAt = 0)

    private val photos = listOf(photo(1, 10, 500, 100), photo(2, 20, 900, 300), photo(3, 10, 100, 200))

    @Test
    fun albumsAreGroupedAndNewestFirst() {
        val albums = albumsOf(photos)
        assertEquals(listOf(20L, 10L), albums.map { it.id })
        assertEquals(600L, albums[1].sizeBytes)
        assertEquals(3L, albums[1].cover.id)
    }

    @Test
    fun sortOrders() {
        assertEquals(listOf(2L, 3L, 1L), photos.sorted(SortOrder.Newest).map { it.id })
        assertEquals(listOf(1L, 3L, 2L), photos.sorted(SortOrder.Oldest).map { it.id })
        assertEquals(listOf(2L, 1L, 3L), photos.sorted(SortOrder.Largest).map { it.id })
    }

    @Test
    fun sizesAreReadable() {
        assertEquals("999 B", formatSize(999))
        assertEquals("214 MB", formatSize(214_000_000))
        assertEquals("1.2 GB", formatSize(1_200_000_000))
    }
}
