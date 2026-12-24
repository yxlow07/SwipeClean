package app.swipeclean.core.media

import android.content.ContentResolver
import android.util.Size
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A small preview. Android keeps these cached, so the full file is not decoded again. */
data class Thumbnail(val id: Long, val modifiedAt: Long, val type: MediaType)

val MediaItem.thumbnail: Thumbnail get() = Thumbnail(id, modifiedAt, type)

const val THUMBNAIL_PX = 384

class ThumbnailFetcher(private val resolver: ContentResolver, private val data: Thumbnail) : Fetcher {
    override suspend fun fetch(): FetchResult = withContext(Dispatchers.IO) {
        val bitmap = resolver.loadThumbnail(mediaUri(data.id, data.type), Size(THUMBNAIL_PX, THUMBNAIL_PX), null)
        ImageFetchResult(bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
    }

    class Factory(private val resolver: ContentResolver) : Fetcher.Factory<Thumbnail> {
        override fun create(data: Thumbnail, options: Options, imageLoader: ImageLoader): Fetcher =
            ThumbnailFetcher(resolver, data)
    }
}

fun thumbnailKey(id: Long, modifiedAt: Long): String = "thumb:$id:$modifiedAt"

class ThumbnailKeyer : Keyer<Thumbnail> {
    override fun key(data: Thumbnail, options: Options): String = thumbnailKey(data.id, data.modifiedAt)
}
