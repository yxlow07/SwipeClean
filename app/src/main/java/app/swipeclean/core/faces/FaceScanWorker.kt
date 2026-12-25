package app.swipeclean.core.faces

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.NotificationCompat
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
import app.swipeclean.core.media.PhotoAccess
import app.swipeclean.core.media.photoAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock

private const val WORK = "faces"
private const val CHANNEL = "faces"
private const val NOTIFICATION = 1
private const val DONE = "done"
private const val TOTAL = "total"

/** Null total means a scan is waiting to start. */
data class ScanState(val done: Int = 0, val total: Int? = null)

/**
 * Runs the scan in the background with a progress notification. Android may stop it at any
 * time and start it again later; it carries on where it was.
 */
class FaceScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as SwipeCleanApp
        if (app.photoAccess() == PhotoAccess.None) return Result.success()
        return try {
            val albums = app.settings.faceAlbums.first()
            val images = app.media.images()
            // With partial access, a photo that cannot be seen may still exist.
            if (app.photoAccess() == PhotoAccess.All) {
                val present = (images + app.media.trashed()).mapTo(HashSet()) { it.id }
                val known = app.faces.dao.stamps().map { it.mediaId } + app.faces.dao.tags().map { it.mediaId }
                val gone = known.distinct().filter { it !in present }
                if (gone.isNotEmpty()) app.faces.forget(gone)
            }
            var shown = 0L
            // Search indexing steps aside until this is done.
            app.heavyWork.withLock {
                app.faceScanner.scan(
                    images.filter { it.bucketId in albums },
                    threshold = { app.settings.settings.first().faceMatch },
                ) { done, total ->
                    setProgress(workDataOf(DONE to done, TOTAL to total))
                    // Android drops notification updates that come too often.
                    if (System.currentTimeMillis() - shown > 1000) {
                        shown = System.currentTimeMillis()
                        showProgress(done, total)
                    }
                }
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SwipeClean", "Face scan failed", e)
            Result.failure()
        }
    }

    private suspend fun showProgress(done: Int, total: Int) {
        val context = applicationContext
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Face scan", NotificationManager.IMPORTANCE_LOW))
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_scan)
            .setContentTitle("Looking for faces")
            .setContentText("$done of $total photos")
            .setProgress(total, done, false)
            .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        try {
            setForeground(ForegroundInfo(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
        } catch (e: IllegalStateException) {
            // Android sometimes refuses this for a job it restarted by itself. The job still runs.
            Log.w("SwipeClean", "Scanning without a notification", e)
        }
    }

    companion object {
        /** [restart] when the choice of albums changed; otherwise a running scan is left alone. */
        fun start(context: Context, restart: Boolean = false) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK,
                if (restart) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<FaceScanWorker>().build(),
            )
        }

        suspend fun stop(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK).await()
        }

        /** Null when no scan is running or waiting. */
        fun state(context: Context): Flow<ScanState?> =
            WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(WORK).map { infos ->
                val info = infos.firstOrNull { !it.state.isFinished } ?: return@map null
                val total = info.progress.getInt(TOTAL, -1)
                ScanState(info.progress.getInt(DONE, 0), total.takeIf { info.state == WorkInfo.State.RUNNING && it >= 0 })
            }
    }
}
