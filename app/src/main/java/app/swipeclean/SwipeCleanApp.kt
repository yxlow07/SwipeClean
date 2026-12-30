package app.swipeclean

import android.app.Application
import android.util.Log
import app.swipeclean.core.bin.BinRepository
import app.swipeclean.core.bin.PurgeWorker
import app.swipeclean.core.data.AppDatabase
import app.swipeclean.core.data.SettingsStore
import app.swipeclean.core.data.compact
import app.swipeclean.core.faces.FaceModels
import app.swipeclean.core.faces.FaceScanner
import app.swipeclean.core.faces.FaceStore
import app.swipeclean.core.faces.NORMAL_LOOK_PX
import app.swipeclean.core.media.MediaSource
import app.swipeclean.core.media.MediaType
import app.swipeclean.core.media.ThumbnailFetcher
import app.swipeclean.core.media.ThumbnailKeyer
import app.swipeclean.core.media.decodeUpright
import app.swipeclean.core.media.mediaUri
import app.swipeclean.core.similar.Indexer
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

/** How long after starting the app looks after its storage. */
private const val TIDY_AFTER_MS = 5_000L

/** Holds the single instance of each shared object. */
class SwipeCleanApp : Application(), SingletonImageLoader.Factory {
    /** Held by whichever long job is using the processor, so that two never run at once. */
    val heavyWork = Mutex()
    val media by lazy { MediaSource(contentResolver) }
    val database by lazy { AppDatabase.open(this) }
    val settings by lazy { SettingsStore(this) }
    val bin by lazy { BinRepository(database.bin(), media) }
    val faces by lazy { FaceStore(database.faces(), File(filesDir, "faces")) }
    val faceScanner by lazy { FaceScanner(contentResolver, faces) { FaceModels(this) } }
    val indexer by lazy {
        // A failed run must not take the app down; the next one carries on.
        val log = CoroutineExceptionHandler { _, error -> Log.e("SwipeClean", "Indexing failed", error) }
        Indexer(this, database.features(), CoroutineScope(SupervisorJob() + Dispatchers.Default + log))
    }

    override fun onCreate() {
        super.onCreate()
        PurgeWorker.schedule(this)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            // Not while the first screen is being drawn.
            delay(TIDY_AFTER_MS)
            try {
                // The version that cut faces as they were shown left these behind.
                File(cacheDir, "faces").deleteRecursively()
                database.compact()
                faces.restoreCrops { id ->
                    runCatching {
                        contentResolver.decodeUpright(mediaUri(id, MediaType.Image), NORMAL_LOOK_PX)
                    }.getOrNull()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("SwipeClean", "Face pictures could not be restored this time", e)
            }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(ThumbnailKeyer())
            add(ThumbnailFetcher.Factory(contentResolver))
        }
        .build()
}
