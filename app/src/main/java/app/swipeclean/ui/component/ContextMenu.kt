package app.swipeclean.ui.component

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import com.composeunstyled.Text
import com.composeunstyled.UnstyledButton
import com.composeunstyled.UnstyledIcon

/** One line of a menu. With [confirm] set, the first tap only shows it and the second acts. */
data class MenuAction(
    val label: String,
    val icon: ImageVector,
    val destructive: Boolean = false,
    val confirm: String? = null,
    val onClick: () -> Unit,
)

/**
 * A menu opened by holding something. It appears at [at] within the surrounding layout, or
 * over its middle when [at] is null, and stays on screen.
 */
@Composable
fun ContextMenu(
    actions: List<MenuAction>,
    onDismiss: () -> Unit,
    at: IntOffset? = null,
    /** When false, a tap outside closes the menu and also reaches what is under it. */
    modal: Boolean = true,
) {
    val position = remember(at) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val point = if (at != null) anchorBounds.topLeft + at
                else anchorBounds.center - IntOffset(popupContentSize.width / 2, popupContentSize.height / 2)
                return IntOffset(
                    point.x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
                    point.y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)),
                )
            }
        }
    }
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = modal)) {
        var confirming by remember { mutableStateOf<String?>(null) }
        Column(
            Modifier
                .padding(8.dp)
                .width(IntrinsicSize.Max)
                .widthIn(min = 180.dp)
                .clip(controlShape)
                .background(Theme.colors.surface)
                .border(1.dp, Theme.colors.muted.copy(alpha = 0.25f), controlShape),
        ) {
            actions.forEach { action ->
                val color = if (action.destructive) Theme.colors.bin else Theme.colors.text
                UnstyledButton(
                    onClick = {
                        if (action.confirm != null && confirming != action.label) {
                            confirming = action.label
                        } else {
                            onDismiss()
                            action.onClick()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    indication = LocalIndication.current,
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        UnstyledIcon(action.icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = color)
                        Text(
                            if (confirming == action.label) action.confirm.orEmpty() else action.label,
                            style = Type.label,
                            color = color,
                        )
                    }
                }
            }
        }
    }
}
