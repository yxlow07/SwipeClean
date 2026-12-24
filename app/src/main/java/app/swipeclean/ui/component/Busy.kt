package app.swipeclean.ui.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.swipeclean.ui.theme.Theme
import com.composables.icons.lucide.LoaderCircle
import com.composables.icons.lucide.Lucide
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon

/**
 * While [busy], blurs [content], swallows every touch and shows a spinner. The system back
 * gesture still works, so a long wait is never a trap.
 */
@Composable
fun BusyOverlay(busy: Boolean, label: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier) {
        // Hidden from screen readers too, or it could still be operated through them.
        Box(if (busy) Modifier.blur(16.dp).clearAndSetSemantics {} else Modifier) { content() }
        if (busy) Spinner(label)
    }
}

@Composable
private fun Spinner(label: String) {
    val turn by rememberInfiniteTransition().animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
    )
    Column(
        Modifier
            .fillMaxSize()
            .background(Theme.colors.background.copy(alpha = 0.4f))
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            }
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        UnstyledIcon(
            Lucide.LoaderCircle,
            contentDescription = "Loading",
            modifier = Modifier.size(48.dp).graphicsLayer { rotationZ = turn },
            tint = Theme.colors.accent,
        )
        Text(label, textAlign = TextAlign.Center)
    }
}
