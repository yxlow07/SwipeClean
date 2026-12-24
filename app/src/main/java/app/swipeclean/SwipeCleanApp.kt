package app.swipeclean

import android.app.Application
import app.swipeclean.core.bin.BinRepository
import app.swipeclean.core.bin.PurgeWorker
import app.swipeclean.core.data.AppDatabase
import app.swipeclean.core.data.SettingsStore
import app.swipeclean.core.media.MediaSource
import app.swipeclean.core.media.ThumbnailFetcher
import app.swipeclean.core.media.ThumbnailKeyer
import app.swipeclean.core.similar.Indexer
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Holds the single instance of each shared object. */
class SwipeCleanApp : Application(), SingletonImageLoader.Factory {
    val media by lazy { MediaSource(contentResolver) }
    val database by lazy { AppDatabase.open(this) }
    val settings by lazy { SettingsStore(this) }
    val bin by lazy { BinRepository(database.bin(), media) }
    val indexer by lazy {
        Indexer(this, database.features(), CoroutineScope(SupervisorJob() + Dispatchers.Default))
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
