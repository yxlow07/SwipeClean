package app.swipeclean.feature.bin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.formatSize
import app.swipeclean.core.media.photoCount
import app.swipeclean.feature.grid.SelectableGrid
import app.swipeclean.ui.component.HoldButton
import app.swipeclean.ui.component.Message
import app.swipeclean.ui.component.Panel
import app.swipeclean.ui.component.PhotoTile
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.component.TopBar
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import com.composeunstyled.Text

/** [daysLeft] is null while the photo has not been moved to the system trash. */
data class BinPhoto(val photo: MediaItem, val daysLeft: Int?) {
    val moved get() = daysLeft != null
}

@Composable
fun BinScreen(
    photos: List<BinPhoto>,
    canManageMedia: Boolean,
    /** With only some photos shared, the app cannot see what is in the system trash. */
    partialAccess: Boolean,
    onMove: () -> Unit,
    onRestore: (Set<Long>) -> Unit,
    onDelete: (Set<Long>) -> Unit,
    onAllowSilent: () -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = 3,
    onColumns: (Int) -> Unit = {},
) {
    var picked by remember { mutableStateOf(emptySet<Long>()) }
    // With media management on, Android no longer asks, so deleting takes two taps here.
    var confirming by remember { mutableStateOf(false) }
    // Acting on the whole bin asks first: true to delete, false to restore.
    var askingAll by remember { mutableStateOf<Boolean?>(null) }
    val present = photos.mapTo(HashSet()) { it.photo.id }
    val selected = picked.filterTo(HashSet()) { it in present }
    // With nothing selected, the actions apply to the whole bin.
    val target: Set<Long> = selected.ifEmpty { present }
    val waiting = photos.count { !it.moved }
    // Only photos already in the system trash can be deleted.
    val deletable = photos.filter { it.moved && it.photo.id in target }.mapTo(HashSet()) { it.photo.id }
    val expired = photos.filter { it.daysLeft == 0 }.mapTo(HashSet()) { it.photo.id }

    Column(modifier) {
        TopBar(
            "Bin",
            subtitle = if (photos.isEmpty()) null
            else "${photoCount(photos.size)}, ${formatSize(photos.sumOf { it.photo.sizeBytes })}",
        )
        if (photos.isEmpty()) {
            if (partialAccess) {
                Message("The bin needs all photos", "You have shared only some photos. Nothing is lost: allow all photos in Android settings to see the bin again.")
            } else {
                Message("The bin is empty", "Swipe a photo up to put it here. You can restore it until its timer runs out.")
            }
            return@Column
        }
        if (waiting > 0) Notice("${photoCount(waiting)} not moved yet", "Move to bin", onMove)
        if (expired.isNotEmpty()) Notice("${photoCount(expired.size)} expired", "Delete now") { onDelete(expired) }
        if (!canManageMedia) Notice("Skip Android's confirmation dialogs", "Set up", onAllowSilent)

        SelectableGrid(
            items = photos,
            key = { it.photo.id },
            state = rememberLazyGridState(),
            columns = columns,
            onColumns = onColumns,
            selected = selected,
            onSelected = {
                picked = it
                confirming = false
            },
            // There is nothing to open here, so a tap picks.
            onOpen = { picked = selected + it.photo.id },
            onHold = { _, _ -> },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { item, chosen, tileModifier ->
            PhotoTile(photo = item.photo, onClick = null, selected = chosen, modifier = tileModifier) {
                Box(Modifier.fillMaxSize()) {
                    Text(
                        text = when (val days = item.daysLeft) {
                            null -> "Not moved"
                            0 -> "Expired"
                            1 -> "1 day"
                            else -> "$days days"
                        },
                        style = Type.counter,
                        color = Theme.colors.text,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .background(Theme.colors.background.copy(alpha = 0.85f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        ) {
            if (confirming) {
                TextAction("Keep", { confirming = false }, filled = false)
                TextAction(
                    "Delete ${photoCount(deletable.size)} for good",
                    {
                        confirming = false
                        onDelete(deletable)
                    },
                    color = Theme.colors.bin,
                )
            } else {
                TextAction(
                    if (selected.isEmpty()) "Restore all" else "Restore ${selected.size}",
                    { if (selected.isEmpty()) askingAll = false else onRestore(target) },
                    filled = false,
                )
                if (deletable.isNotEmpty()) {
                    TextAction(
                        if (selected.isEmpty()) "Delete all" else "Delete ${deletable.size}",
                        {
                            when {
                                selected.isEmpty() -> askingAll = true
                                canManageMedia -> confirming = true
                                else -> onDelete(deletable)
                            }
                        },
                        color = Theme.colors.bin,
                    )
                }
            }
        }
    }
    askingAll?.let { delete ->
        val ids = if (delete) deletable else present
        val what = photoCount(ids.size)
        Panel(if (delete) "Delete $what for good?" else "Restore $what?", { askingAll = null }) {
            Text(
                if (delete) "They cannot be brought back." else "They go back to where they were.",
                style = Type.label,
                color = Theme.colors.muted,
            )
            HoldButton(
                label = if (delete) "Hold to delete all" else "Hold to restore all",
                color = if (delete) Theme.colors.bin else Theme.colors.accent,
                onHeld = {
                    askingAll = null
                    if (delete) onDelete(ids) else onRestore(ids)
                },
            )
            TextAction("Cancel", { askingAll = null }, filled = false)
        }
    }
}

@Composable
private fun Notice(text: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = Type.label, color = Theme.colors.muted, modifier = Modifier.weight(1f))
        TextAction(action, onClick, filled = false)
    }
}
