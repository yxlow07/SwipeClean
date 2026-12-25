package app.swipeclean.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import com.composeunstyled.Text
import kotlinx.coroutines.launch
import kotlin.math.ceil

private const val HOLD_MILLIS = 3000

/**
 * A button that acts only after being held for three seconds, filling as it goes. Letting go
 * early does nothing. Time is counted from the frames, not animated, so that turning
 * animations off cannot shorten it.
 */
@Composable
fun HoldButton(label: String, color: Color, onHeld: () -> Unit, modifier: Modifier = Modifier) {
    var held by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val act by rememberUpdatedState(onHeld)
    Box(
        modifier = modifier
            .testTag("hold")
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(controlShape)
            .background(color.copy(alpha = 0.18f))
            .drawBehind { drawRect(color, size = size.copy(width = size.width * held)) }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val filling = scope.launch {
                        val start = withFrameMillis { it }
                        while (held < 1f) held = withFrameMillis { ((it - start).toFloat() / HOLD_MILLIS).coerceAtMost(1f) }
                        act()
                    }
                    tryAwaitRelease()
                    filling.cancel()
                    held = 0f
                })
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                // For screen readers, whose own "touch and hold" is the deliberate step.
                onLongClick(label) {
                    act()
                    true
                }
            }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (held == 0f) label else "Keep holding, ${ceil((1 - held) * HOLD_MILLIS / 1000).toInt()}",
            style = Type.label,
            color = if (held > 0.5f) Theme.colors.onAccent else Theme.colors.text,
        )
    }
}
