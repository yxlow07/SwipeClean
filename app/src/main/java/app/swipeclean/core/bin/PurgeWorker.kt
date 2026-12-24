package app.swipeclean.core.bin

import android.content.Context
import android.provider.MediaStore
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.swipeclean.SwipeCleanApp
import app.swipeclean.core.media.MediaUnavailableException
import app.swipeclean.core.media.PhotoAccess
import app.swipeclean.core.media.photoAccess
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

/**
 * Deletes expired photos in the background. This is only possible without a dialog when
 * the user granted media management; otherwise the app asks next time it is open.
 */
class PurgeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as SwipeCleanApp
        if (!MediaStore.canManageMedia(app) || app.photoAccess() != PhotoAccess.All) return Result.success()
        return try {
            app.bin.reconcile()
            val days = app.settings.settings.first().retentionDays
            // The next run, or the next launch, confirms the result and retries what is left.
            app.bin.deleteRequest(app.bin.expired(days))?.send()
            Result.success()
        } catch (_: MediaUnavailableException) {
            Result.retry()
        }
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "purge",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<PurgeWorker>(6, TimeUnit.HOURS).build(),
            )
        }
    }
}
