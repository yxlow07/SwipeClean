package app.swipeclean.core.data

import android.util.Log
import androidx.room3.RoomDatabase
import androidx.room3.useWriterConnection
import kotlin.coroutines.cancellation.CancellationException

/** Rebuilding the database is only worth it when at least this much of it is unused. */
private const val WORTH_REBUILDING = 8L * 1024 * 1024

/**
 * Hands back space the database no longer needs: what deleted rows left behind, and the log
 * of recent writes, which otherwise stays as large as it has ever been. Safe to call at any
 * time; when the database is busy it simply does less.
 */
suspend fun RoomDatabase.compact() {
    try {
        useWriterConnection { connection ->
            suspend fun number(sql: String) = connection.usePrepared(sql) { if (it.step()) it.getLong(0) else 0L }
            if (number("PRAGMA freelist_count") * number("PRAGMA page_size") >= WORTH_REBUILDING) {
                connection.usePrepared("VACUUM") { it.step() }
            }
            connection.usePrepared("PRAGMA wal_checkpoint(TRUNCATE)") { it.step() }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("SwipeClean", "The database could not be compacted this time", e)
    }
}
