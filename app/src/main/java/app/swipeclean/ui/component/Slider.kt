package app.swipeclean.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import app.swipeclean.ui.theme.Theme

/**
 * Drag or tap to choose a point from 0 to 1. It keeps the touch, so nothing around it pages,
 * scrolls or swipes. [onDone] is called when the finger lifts.
 */
@Composable
fun Slider(
    fraction: Float,
    description: String,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val track = Theme.colors.muted.copy(alpha = 0.35f)
    val accent = Theme.colors.accent
    Canvas(
        modifier
            .height(48.dp)
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                setProgress {
                    change(it.coerceIn(0f, 1f))
                    done()
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    fun move(x: Float) = change((x / size.width).coerceIn(0f, 1f))
                    val down = awaitFirstDown()
                    down.consume()
                    move(down.position.x)
                    drag(down.id) {
                        it.consume()
                        move(it.position.x)
                    }
                    done()
                }
            },
    ) {
        val y = size.height / 2
        val x = size.width * fraction
        drawLine(track, Offset(0f, y), Offset(size.width, y), 4.dp.toPx(), StrokeCap.Round)
        drawLine(accent, Offset(0f, y), Offset(x, y), 4.dp.toPx(), StrokeCap.Round)
        drawCircle(accent, 8.dp.toPx(), Offset(x, y))
    }
}
