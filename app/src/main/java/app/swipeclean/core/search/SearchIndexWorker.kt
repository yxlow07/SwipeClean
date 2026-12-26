package app.swipeclean.core.search

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.workDataOf
import app.swipeclean.R
import app.swipeclean.SwipeCleanApp
import app.swipeclean.core.data.compact
import app.swipeclean.core.media.PhotoAccess
import app.swipeclean.core.media.photoAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock

private const val WORK = "search"
private const val CHANNEL = "search"
private const val NOTIFICATION = 2
private const val DONE = "done"
private const val TOTAL = "total"
private const val TEXT = "text"
private const val RATE = "rate"
/** SQLite takes a limited number of values in one statement. */
private const val CHUNK = 500

/** Null total means indexing is waiting to start. */
data class IndexProgress(
    val done: Int = 0,
    val total: Int? = null,
    val readingText: Boolean = false,
    val photosPerSecond: Float? = null,
)

/**
 * Indexes in the background with a progress notification. Android may stop it at any time,
 * for instance after six hours in a day, and start it again later; it carries on where it was.
 */
class SearchIndexWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as SwipeCleanApp
        if (app.photoAccess() == PhotoAccess.None) return Result.success()
        return try {
            val images = app.media.images()
            val dao = app.database.search()
            // With partial access, a photo that cannot be seen may still exist.
            if (app.photoAccess() == PhotoAccess.All) {
                val present = (images + app.media.trashed()).mapTo(HashSet()) { it.id }
                dao.looked().map { it.mediaId }.filter { it !in present }.chunked(CHUNK).forEach { dao.forgetLooks(it) }
                dao.read().map { it.mediaId }.filter { it !in present }.chunked(CHUNK).forEach { dao.forgetTexts(it) }
            }
            val indexer = SearchIndexer(app.contentResolver, dao)
            // One batch at a time, so that a face scan gets in after at most one of them.
            val turn: suspend (suspend () -> Unit) -> Unit = { batch -> app.heavyWork.withLock { batch() } }
            indexer.look(images, { PictureModel(app) }, turn, report(text = false))
            indexer.read(images, turn, report(text = true))
            app.database.compact()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SwipeClean", "Indexing for search failed", e)
            Result.failure()
        }
    }

    private fun report(text: Boolean): suspend (Int, Int) -> Unit {
        var shown = 0L
        var started = 0L
        return { done, total ->
            // A pass begins by reporting nothing done, so this times the photos and not the model loading.
            if (done == 0) started = SystemClock.elapsedRealtime()
            val rate = photosPerSecond(done, SystemClock.elapsedRealtime() - started)
            setProgress(workDataOf(DONE to done, TOTAL to total, TEXT to text, RATE to (rate ?: 0f)))
            // Android drops notification updates that come too often.
            if (System.currentTimeMillis() - shown > 1000) {
                shown = System.currentTimeMillis()
                showProgress(if (text) "Reading text in photos" else "Looking at photos", done, total, rate)
            }
        }
    }

    private suspend fun showProgress(title: String, done: Int, total: Int, rate: Float?) {
        val context = applicationContext
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Search index", NotificationManager.IMPORTANCE_LOW))
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_scan)
            .setContentTitle(title)
            .setContentText("$done of $total photos" + rate?.let { ", ${speed(it)}" }.orEmpty())
            .setProgress(total, done, false)
            .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        try {
            setForeground(ForegroundInfo(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
        } catch (e: IllegalStateException) {
            // Android sometimes refuses this for a job it restarted by itself. The job still runs.
            Log.w("SwipeClean", "Indexing without a notification", e)
        }
    }

    companion object {
        fun start(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SearchIndexWorker>()
                    .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                    .build(),
            )
        }

        suspend fun stop(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK).await()
        }

        /** Null when nothing is running or waiting. */
        fun state(context: Context): Flow<IndexProgress?> =
            WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(WORK).map { infos ->
                val info = infos.firstOrNull { !it.state.isFinished } ?: return@map null
                val total = info.progress.getInt(TOTAL, -1)
                IndexProgress(
                    info.progress.getInt(DONE, 0),
                    total.takeIf { info.state == WorkInfo.State.RUNNING && it >= 0 },
                    info.progress.getBoolean(TEXT, false),
                    info.progress.getFloat(RATE, 0f).takeIf { it > 0f },
                )
            }
    }
}
