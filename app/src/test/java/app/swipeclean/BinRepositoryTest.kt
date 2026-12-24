package app.swipeclean

import android.app.PendingIntent
import app.swipeclean.core.bin.BinRepository
import app.swipeclean.core.data.BinDao
import app.swipeclean.core.data.BinEntry
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.MediaUnavailableException
import app.swipeclean.core.media.PhotoLibrary
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BinRepositoryTest {
    private class MemoryDao(val rows: MutableList<BinEntry>) : BinDao {
        override fun observeAll() = flowOf(rows.toList())
        override suspend fun all() = rows.toList()
        override suspend fun upsert(entries: List<BinEntry>) { rows += entries }
        override suspend fun markTrashed(ids: List<Long>, at: Long) = Unit
        override suspend fun remove(ids: List<Long>) { rows.removeAll { it.mediaId in ids } }
    }

    private object BrokenLibrary : PhotoLibrary {
        override suspend fun images(): List<MediaItem> = throw MediaUnavailableException()
        override suspend fun trashed(): List<MediaItem> = throw MediaUnavailableException()
        override suspend fun trashRequest(ids: List<Long>, trashed: Boolean): PendingIntent = error("unused")
        override suspend fun deleteRequest(ids: List<Long>): PendingIntent = error("unused")
    }

    @Test
    fun aFailedReadForgetsNothing() = runTest {
        val dao = MemoryDao(mutableListOf(BinEntry(1, 100, 5, stagedAt = 0, trashedAt = 1)))
        val bin = BinRepository(dao, BrokenLibrary)
        assertThrows(MediaUnavailableException::class.java) { kotlinx.coroutines.runBlocking { bin.reconcile() } }
        assertEquals(1, dao.rows.size)
    }
}
