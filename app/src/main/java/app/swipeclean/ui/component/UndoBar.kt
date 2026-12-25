package app.swipeclean.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import com.composeunstyled.Text
import kotlinx.coroutines.delay

private const val SHOWN_MILLIS = 6000L

/** Says what was just done and offers to take it back, for a few seconds. */
@Composable
fun UndoBar(
    message: String,
    /** What was done; the time starts again when it changes. */
    of: Any,
    onUndo: () -> Unit,
    onTimeout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(of) {
        delay(SHOWN_MILLIS)
        onTimeout()
    }
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(controlShape)
            .background(Theme.colors.text).padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, style = Type.label, color = Theme.colors.background, maxLines = 2, modifier = Modifier.weight(1f))
        TextAction("Undo", onUndo)
    }
}
