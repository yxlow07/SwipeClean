package app.swipeclean.ui.component

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import app.swipeclean.ui.theme.Theme
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Trash2
import com.composeunstyled.UnstyledButton
import com.composeunstyled.UnstyledIcon

/** The top half of an oval, wider than it is tall. */
private val halfOval = GenericShape { size, _ ->
    arcTo(Rect(0f, 0f, size.width, size.height * 2), 180f, 180f, forceMoveTo = false)
    close()
}

/** Sits on the bottom edge wherever photos can be binned. */
@Composable
fun BinButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    UnstyledButton(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth(0.6f)
            .height(60.dp)
            .clip(halfOval)
            .background(Theme.colors.bin),
        indication = LocalIndication.current,
    ) {
        UnstyledIcon(Lucide.Trash2, contentDescription = "Bin", modifier = Modifier.size(20.dp), tint = Theme.colors.onAccent)
    }
}
