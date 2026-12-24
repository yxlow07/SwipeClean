package app.swipeclean.ui.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import com.composeunstyled.Text

/**
 * While [busy], blurs [content], swallows every touch and shows a ring. It fills as
 * [progress] rises, and turns while there is nothing to count. The system back gesture still
 * works, so a long wait is never a trap.
 */
@Composable
fun BusyOverlay(
    busy: Boolean,
    label: String,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    content: @Composable () -> Unit,
) {
    Box(modifier) {
        // Hidden from screen readers too, or it could still be operated through them.
        Box(if (busy) Modifier.blur(24.dp).clearAndSetSemantics {} else Modifier) { content() }
        if (busy) Waiting(label, progress)
    }
}

@Composable
private fun Waiting(label: String, progress: Float?) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Theme.colors.background.copy(alpha = 0.6f))
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            }
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Ring(progress)
            if (progress != null) Text("${(progress * 100).toInt()}%", style = Type.title)
        }
        Text(label, style = Type.label, color = Theme.colors.muted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Ring(progress: Float?) {
    val turn by rememberInfiniteTransition().animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
    )
    // Progress arrives in batches; the arc glides between them.
    val filled by animateFloatAsState(progress ?: 0f, tween(400))
    val accent = Theme.colors.accent
    val track = Theme.colors.muted.copy(alpha = 0.2f)
    Canvas(Modifier.size(112.dp).semantics { contentDescription = "Loading" }) {
        val width = 6.dp.toPx()
        val stroke = Stroke(width, cap = StrokeCap.Round)
        val inset = Offset(width / 2, width / 2)
        val arc = Size(size.width - width, size.height - width)
        drawArc(track, 0f, 360f, false, inset, arc, style = stroke)
        if (progress == null) {
            drawArc(accent, turn - 90f, 80f, false, inset, arc, style = stroke)
        } else {
            drawArc(accent, -90f, 360f * filled, false, inset, arc, style = stroke)
        }
    }
}
