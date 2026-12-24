package app.swipeclean.core.bin

import android.app.PendingIntent
import app.swipeclean.core.data.BinDao
import app.swipeclean.core.data.BinEntry
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.PhotoLibrary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Android accepts at most this many photos in one request. */
private const val REQUEST_LIMIT = 2000

/**
 * The bin. Photos are first staged (recorded only), then moved to the system trash.
 *
 * Requests are fire and forget: whatever the user answers, [reconcile] reads the real
 * state afterwards and updates the records.
 */
class BinRepository(private val dao: BinDao, private val media: PhotoLibrary) {
    val entries: Flow<List<BinEntry>> = dao.observeAll()
    private val reconciling = Mutex()

    suspend fun stage(photos: List<MediaItem>) {
        val now = System.currentTimeMillis()
        dao.upsert(photos.map { BinEntry(it.id, it.sizeBytes, it.takenAt, stagedAt = now) })
    }

    suspend fun unstage(ids: List<Long>) = dao.remove(ids)

    /** Must only run with access to all photos, or unseen photos would look deleted. */
    /**
     * The device is read inside the lock. A snapshot taken earlier could predate a request
     * that has since finished, and make its photos look like they are gone.
     */
    suspend fun reconcile() = reconciling.withLock {
        val entries = dao.all()
        if (entries.isEmpty()) return@withLock
        // A failed query throws here, before anything is forgotten.
        val changes = reconcile(entries, media.images(), media.trashed())
        changes.forget.chunked(500).forEach { dao.remove(it) }
        changes.nowTrashed.chunked(500).forEach { dao.markTrashed(it, System.currentTimeMillis()) }
    }

    /** A request to move the staged photos to the trash, or null if there are none. */
    suspend fun moveRequest(): PendingIntent? {
        val ids = dao.all().filter { it.trashedAt == null }.map { it.mediaId }.take(REQUEST_LIMIT)
        return if (ids.isEmpty()) null else media.trashRequest(ids, trashed = true)
    }

    suspend fun restoreRequest(ids: Set<Long>): PendingIntent? {
        val safe = verified(ids)
        return if (safe.isEmpty()) null else media.trashRequest(safe, trashed = false)
    }

    /** A request to delete for good. Only ever covers photos this app put in the trash. */
    suspend fun deleteRequest(ids: Set<Long>): PendingIntent? {
        val safe = verified(ids)
        return if (safe.isEmpty()) null else media.deleteRequest(safe)
    }

    suspend fun expired(retentionDays: Int): Set<Long> {
        val now = System.currentTimeMillis()
        return dao.all().filter { isExpired(it, now, retentionDays) }.mapTo(HashSet()) { it.mediaId }
    }

    private suspend fun verified(ids: Set<Long>): List<Long> =
        verifiedInTrash(dao.all().filter { it.mediaId in ids }, media.trashed()).take(REQUEST_LIMIT)
}
