package app.swipeclean.core.search

import android.content.ContentResolver
import android.util.Size
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.THUMBNAIL_PX
import app.swipeclean.core.media.decodeUpright

/** Small text is lost in a thumbnail. */
private const val TEXT_PX = 1600

/** Prepares photos for search: first what they show, then the text in them. */
class SearchIndexer(private val resolver: ContentResolver, private val dao: SearchDao) {
    suspend fun look(
        photos: List<MediaItem>,
        model: () -> PictureModel,
        turn: suspend (suspend () -> Unit) -> Unit,
        onProgress: suspend (Int, Int) -> Unit,
    ) {
        val todo = pending(photos, dao.looked())
        if (todo.isEmpty()) return
        model().use { open ->
            inBatches(todo, onProgress, turn, work = { photo ->
                val picture = unreadable { resolver.loadThumbnail(photo.uri, Size(THUMBNAIL_PX, THUMBNAIL_PX), null) }
                Look(photo.id, photo.modifiedAt, picture?.let { open.embed(it).packed() } ?: ByteArray(0))
            }, save = dao::saveLooks)
        }
    }

    suspend fun read(
        photos: List<MediaItem>,
        turn: suspend (suspend () -> Unit) -> Unit,
        onProgress: suspend (Int, Int) -> Unit,
    ) {
        val todo = pending(photos, dao.read())
        if (todo.isEmpty()) return
        PageReader().use { reader ->
            inBatches(todo, onProgress, turn, work = { photo ->
                val picture = unreadable { resolver.decodeUpright(photo.uri, TEXT_PX) }
                PageText(photo.id, photo.modifiedAt, picture?.let(reader::read).orEmpty())
            }, save = dao::saveTexts)
        }
    }

    /**
     * Null for a broken file, which is then not tried again until it changes. A lost permission
     * is not the file's fault, so it stops the run instead.
     */
    private fun <T> unreadable(decode: () -> T): T? = try {
        decode()
    } catch (e: SecurityException) {
        throw e
    } catch (e: Exception) {
        null
    }
}
