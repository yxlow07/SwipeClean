package app.swipeclean.feature.grid

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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

/** The photo under [point], if there is one. */
fun LazyGridState.indexAt(point: Offset): Int? {
    // Item offsets are measured from the start of the content, which the viewport begins before.
    val target = point.round() + IntOffset(0, layoutInfo.viewportStartOffset)
    return layoutInfo.visibleItemsInfo.firstOrNull { it.size.toIntRect().contains(target - it.offset) }?.index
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

/** Tap a photo; or hold one, then drag to take in everything up to the finger. */
fun Modifier.selectByDrag(
    onTap: (Offset) -> Unit,
    onStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onEnd: () -> Unit,
) = pointerInput(Unit) { detectTapGestures { onTap(it) } }
    // Listed second so it hears first, and a long press never also counts as a tap.
    .pointerInput(Unit) {
        detectDragGesturesAfterLongPress(
            onDragStart = onStart,
            onDrag = { change, _ -> onDrag(change.position) },
            onDragEnd = onEnd,
            onDragCancel = onEnd,
        )
    }
