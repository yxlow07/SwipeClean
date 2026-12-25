package app.swipeclean.ui.component

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.formatDuration
import app.swipeclean.core.media.thumbnail
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import coil3.compose.AsyncImage
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Lucide
import com.composeunstyled.Text
import com.composeunstyled.UnstyledButton
import com.composeunstyled.UnstyledIcon

val controlShape = RoundedCornerShape(12.dp)
private val tileShape = RoundedCornerShape(2.dp)

/** A thumbnail in a grid. [overlay] draws labels on top of it. */
@Composable
fun PhotoTile(
    photo: MediaItem,
    /** Null when the list around the tile handles touch itself. */
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    /** Fill the square, or show the whole picture inside it. */
    scale: ContentScale = ContentScale.Crop,
    overlay: @Composable () -> Unit = {},
) {
    val colors = Theme.colors
    Box(
        modifier
            .clip(tileShape)
            .background(colors.surface)
            .semantics { this.selected = selected }
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        AsyncImage(
            model = photo.thumbnail,
            contentDescription = if (photo.isVideo) "Video" else "Photo",
            contentScale = scale,
            modifier = Modifier.fillMaxSize(),
        )
        overlay()
        if (photo.isVideo) {
            Text(
                formatDuration(photo.durationMillis),
                style = Type.counter,
                color = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.55f), tileShape).padding(horizontal = 4.dp),
            )
        }
        if (selected) {
            Box(Modifier.fillMaxSize().border(3.dp, colors.accent, tileShape)) {
                UnstyledIcon(
                    Lucide.Check,
                    contentDescription = null,
                    modifier = Modifier.align(Alignment.TopEnd).background(colors.accent).padding(2.dp).size(18.dp),
                    tint = colors.onAccent,
                )
            }
        }
    }
}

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

/**
 * A quieter button on a tile of its own. Unlike a text-only [TextAction], its edge shows, so
 * it lines up with the writing above it.
 */
@Composable
fun TileAction(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Theme.colors.text) {
    UnstyledButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp).clip(controlShape).background(Theme.colors.surface),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        indication = LocalIndication.current,
    ) {
        Text(label, style = Type.label, color = color)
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
