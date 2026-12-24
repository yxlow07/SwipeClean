package app.swipeclean.ui.component

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.Lucide
import com.composeunstyled.Text
import com.composeunstyled.UnstyledButton
import com.composeunstyled.UnstyledIcon

val controlShape = RoundedCornerShape(12.dp)

@Composable
fun IconAction(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Theme.colors.text,
) {
    UnstyledButton(
        onClick = onClick,
        modifier = modifier.size(48.dp).clip(controlShape),
        indication = LocalIndication.current,
    ) {
        UnstyledIcon(icon, contentDescription = description, modifier = Modifier.size(22.dp), tint = tint)
    }
}

/** A filled button for the main action of a screen, or a quiet one when [filled] is false. */
@Composable
fun TextAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    color: Color = Theme.colors.accent,
) {
    UnstyledButton(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(controlShape)
            .background(if (filled) color else Color.Transparent),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        indication = LocalIndication.current,
    ) {
        Text(label, style = Type.label, color = if (filled) Theme.colors.onAccent else color)
    }
}

/** A selectable option, used for sort orders and settings. */
@Composable
fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = Theme.colors
    UnstyledButton(
        onClick = onClick,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(controlShape)
            .background(if (selected) colors.text else colors.surface),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        indication = LocalIndication.current,
    ) {
        Text(label, style = Type.label, color = if (selected) colors.background else colors.text)
    }
}

@Composable
fun TopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = if (onBack == null) 16.dp else 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconAction(Lucide.ArrowLeft, "Back", onBack)
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(title, style = if (onBack == null) Type.display else Type.title, maxLines = 1)
            if (subtitle != null) Text(subtitle, style = Type.label, color = Theme.colors.muted, maxLines = 1)
        }
        actions()
    }
}

/** A screen with nothing to show: what that means, and what to do about it. */
@Composable
fun Message(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = Type.title, textAlign = TextAlign.Center)
        Text(body, color = Theme.colors.muted, textAlign = TextAlign.Center)
        if (action != null) TextAction(action, onAction, Modifier.padding(top = 8.dp))
    }
}
