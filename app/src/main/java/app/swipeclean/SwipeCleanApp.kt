package app.swipeclean

import android.app.Application
import android.util.Log
import app.swipeclean.core.bin.BinRepository
import app.swipeclean.core.bin.PurgeWorker
import app.swipeclean.core.data.AppDatabase
import app.swipeclean.core.data.SettingsStore
import app.swipeclean.core.faces.FaceModels
import app.swipeclean.core.faces.FaceScanner
import app.swipeclean.core.faces.FaceStore
import app.swipeclean.core.media.MediaSource
import app.swipeclean.core.media.ThumbnailFetcher
import app.swipeclean.core.media.ThumbnailKeyer
import app.swipeclean.core.similar.Indexer
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import java.io.File
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex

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
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(ThumbnailKeyer())
            add(ThumbnailFetcher.Factory(contentResolver))
        }
        .build()
}
