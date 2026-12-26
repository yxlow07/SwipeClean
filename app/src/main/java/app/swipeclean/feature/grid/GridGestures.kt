package app.swipeclean.feature.grid

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.toIntRect

/** How far two fingers must spread or close to change the number of columns by one. */
private const val PINCH_STEP = 1.25f

/** The key of the tile under [point], if there is one. */
fun LazyGridState.keyAt(point: Offset): Any? {
    // Item offsets are measured from the start of the content, which the viewport begins before.
    val target = point.round() + IntOffset(0, layoutInfo.viewportStartOffset)
    return layoutInfo.visibleItemsInfo.firstOrNull { it.size.toIntRect().contains(target - it.offset) }?.key
}

/** Two fingers apart shows fewer, larger photos. Seen before scrolling, so the two don't fight. */
fun Modifier.pinchColumns(onStep: (Int) -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var zoom = 1f
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) {
                zoom *= event.calculateZoom()
                event.changes.forEach { it.consume() }
                if (zoom > PINCH_STEP) {
                    onStep(-1)
                    zoom = 1f
                } else if (zoom < 1 / PINCH_STEP) {
                    onStep(1)
                    zoom = 1f
                }
            }
        } while (event.changes.any { it.pressed })
    }
}

/**
 * Tap a tile; or hold one, then drag. [onCancel] is for a touch the system takes away, which
 * must not count as letting go. Without [onDoubleTap] a tap is acted on at once.
 */
fun Modifier.selectByDrag(
    onTap: (Offset) -> Unit,
    onStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onEnd: () -> Unit,
    onCancel: () -> Unit = onEnd,
    onDoubleTap: ((Offset) -> Unit)? = null,
) = pointerInput(Unit) { detectTapGestures(onDoubleTap = onDoubleTap) { onTap(it) } }
    // Listed second so it hears first, and a long press never also counts as a tap.
    .pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            onStart(held.position)
            while (true) {
                // Taken before the grid's own scrolling can see it and claim the finger.
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                // A cancelled touch arrives as a release that is already used up.
                val cancelled = change == null || (!change.pressed && change.isConsumed)
                change?.consume()
                if (cancelled) {
                    onCancel()
                    break
                }
                if (!change!!.pressed) {
                    onEnd()
                    break
                }
                onDrag(change.position)
            }
        }
    }

/** How fast to scroll for a finger held at [y], faster the nearer the end, up to [max] a frame. */
fun edgeScroll(y: Float, height: Int, edge: Float, max: Float): Float = when {
    y < edge -> -((edge - y) / 4).coerceAtMost(max)
    y > height - edge -> ((y - height + edge) / 4).coerceAtMost(max)
    else -> 0f
}
