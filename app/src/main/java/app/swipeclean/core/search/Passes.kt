package app.swipeclean.core.search

import app.swipeclean.core.data.Stamp
import app.swipeclean.core.media.MediaItem
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val BATCH = 16

/** Photos not yet looked at in their present form. Videos are not indexed. */
fun pending(photos: List<MediaItem>, known: List<Stamp>): List<MediaItem> {
    val done = known.associate { it.mediaId to it.modifiedAt }
    return photos.filter { !it.isVideo && done[it.id] != it.modifiedAt }
}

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
