package app.swipeclean.core.search

import app.swipeclean.core.data.Stamp
import app.swipeclean.core.media.MediaItem
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.Locale

private const val BATCH = 16

/** Photos not yet looked at in their present form. Videos are not indexed. */
fun pending(photos: List<MediaItem>, known: List<Stamp>): List<MediaItem> {
    val done = known.associate { it.mediaId to it.modifiedAt }
    return photos.filter { !it.isVideo && done[it.id] != it.modifiedAt }
}

/** The speed of a pass so far, or null before there is anything to measure. */
fun photosPerSecond(done: Int, elapsedMillis: Long): Float? =
    if (done > 0 && elapsedMillis > 0) done * 1000f / elapsedMillis else null

fun speed(photosPerSecond: Float): String = String.format(Locale.US, "%.1f photos/s", photosPerSecond)

/** Works through [todo], saving as it goes, so a stopped run loses one batch at most. */
suspend fun <T> inBatches(
    todo: List<MediaItem>,
    onProgress: suspend (done: Int, total: Int) -> Unit,
    /** Wraps each batch, to take turns with other heavy work. */
    turn: suspend (suspend () -> Unit) -> Unit = { it() },
    work: suspend (MediaItem) -> T,
    save: suspend (List<T>) -> Unit,
) {
    if (todo.isEmpty()) return
    onProgress(0, todo.size)
    var done = 0
    for (batch in todo.chunked(BATCH)) {
        turn {
            save(batch.map { currentCoroutineContext().ensureActive(); work(it) })
        }
        done += batch.size
        onProgress(done, todo.size)
    }
}
