package app.swipeclean

import app.swipeclean.core.bin.daysLeft
import app.swipeclean.core.bin.isExpired
import app.swipeclean.core.bin.reconcile
import app.swipeclean.core.bin.retentionMillis
import app.swipeclean.core.bin.verifiedInTrash
import app.swipeclean.core.data.BinEntry
import app.swipeclean.core.media.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BinRulesTest {
    private val day = 86_400_000L

    private fun photo(id: Long, size: Long = 100, takenAt: Long = 5) = MediaItem(id, 1, "A", size, takenAt, 0)

    private fun entry(id: Long, trashedAt: Long? = null) = BinEntry(id, 100, 5, stagedAt = 0, trashedAt = trashedAt)

    @Test
    fun stagedPhotoFoundInTrashIsMarkedMoved() {
        val result = reconcile(listOf(entry(1)), present = emptyList(), trashed = listOf(photo(1)))
        assertEquals(listOf(1L), result.nowTrashed)
        assertEquals(emptyList<Long>(), result.forget)
    }

    @Test
    fun stagedPhotoStaysStagedWhileInTheLibrary() {
        val result = reconcile(listOf(entry(1)), present = listOf(photo(1)), trashed = emptyList())
        assertEquals(emptyList<Long>(), result.forget + result.nowTrashed)
    }

    @Test
    fun restoredOrDeletedElsewhereIsForgotten() {
        val result = reconcile(listOf(entry(1, trashedAt = 1), entry(2, trashedAt = 1)), listOf(photo(1)), emptyList())
        assertEquals(listOf(1L, 2L), result.forget)
    }

    @Test
    fun aReusedIdIsNeverTreatedAsTheRecordedPhoto() {
        val other = photo(1, size = 999)
        val entries = listOf(entry(1, trashedAt = 1))
        assertEquals(emptyList<Long>(), verifiedInTrash(entries, listOf(other)))
        assertEquals(listOf(1L), reconcile(entries, emptyList(), listOf(other)).forget)
    }

    @Test
    fun onlyRecordedAndMovedPhotosCanBeDeleted() {
        val trashed = listOf(photo(1), photo(2), photo(3))
        assertEquals(listOf(1L), verifiedInTrash(listOf(entry(1, trashedAt = 1), entry(2)), trashed))
    }

    @Test
    fun stagedPhotosNeverExpire() {
        assertFalse(isExpired(entry(1), now = 1_000 * day, retentionDays = 3))
    }

    @Test
    fun expiryCountsFromTheMove() {
        assertFalse(isExpired(entry(1, trashedAt = day), now = 4 * day - 1, retentionDays = 3))
        assertTrue(isExpired(entry(1, trashedAt = day), now = 4 * day, retentionDays = 3))
        assertEquals(3, daysLeft(trashedAt = 0, now = 1, retentionDays = 3))
        assertEquals(1, daysLeft(trashedAt = 0, now = 3 * day - 1, retentionDays = 3))
        assertEquals(0, daysLeft(trashedAt = 0, now = 3 * day, retentionDays = 3))
        assertEquals(60_000L, retentionMillis(0))
    }
}
