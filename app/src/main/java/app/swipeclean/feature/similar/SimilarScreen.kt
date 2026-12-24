package app.swipeclean.feature.similar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import app.swipeclean.core.similar.Progress
import app.swipeclean.core.similar.SimilarGroup
import app.swipeclean.ui.component.Message
import app.swipeclean.ui.component.PhotoTile
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.component.TopBar
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import com.composeunstyled.Text

/** [groups] is null until the first comparison is done. Nothing is selected for you. */
@Composable
fun SimilarScreen(
    title: String,
    groups: List<SimilarGroup>?,
    progress: Progress?,
    complete: Boolean,
    canUndo: Boolean,
    onBin: (List<MediaItem>) -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    var picked by remember { mutableStateOf(emptySet<Long>()) }
    val all = groups.orEmpty().flatMap { it.photos }
    val selected = all.filter { it.id in picked }

    Column(modifier) {
        TopBar(
            title,
            subtitle = progress?.let { "Looking at photos, ${it.done} of ${it.total}" }
                ?: groups?.takeIf { it.isNotEmpty() }?.let { found ->
                    "Up to ${formatSize(found.sumOf { it.extraBytes })} to free"
                },
            onBack = onBack,
        )
        when {
            groups == null -> Message("Comparing photos", "This happens on your phone and only takes long the first time.", Modifier.weight(1f))
            groups.isEmpty() -> Message(
                if (complete) "No look-alikes" else "Nothing alike yet",
                when {
                    complete -> "Every photo here is different enough from the others."
                    progress != null -> "Groups appear once the photos have been compared."
                    else -> "No groups among the photos compared so far."
                },
                Modifier.weight(1f),
            )
            else -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                items(groups, key = { it.best.id }) { group ->
                    GroupRow(
                        group = group,
                        picked = picked,
                        onToggle = { id -> picked = if (id in picked) picked - id else picked + id },
                        onSelectRest = { picked = picked - group.best.id + group.extras.map { it.id } },
                    )
                }
            }
        }
        val emptied = groups.orEmpty().count { group -> group.photos.all { it.id in picked } }
        if (emptied > 0) {
            Text(
                if (emptied == 1) "Every photo in 1 group is selected. None of it will be kept."
                else "Every photo in $emptied groups is selected. None of them will be kept.",
                style = Type.label,
                color = Theme.colors.bin,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (selected.isNotEmpty() || canUndo) {
            Row(
                Modifier.fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            ) {
                if (canUndo) TextAction("Undo", onUndo, filled = false)
                if (selected.isNotEmpty()) {
                    TextAction(
                        "Bin ${photoCount(selected.size)}",
                        {
                            onBin(selected)
                            picked = emptySet()
                        },
                        color = Theme.colors.bin,
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupRow(group: SimilarGroup, picked: Set<Long>, onToggle: (Long) -> Unit, onSelectRest: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${group.photos.size} alike, ${formatSize(group.extraBytes)} extra",
                style = Type.label,
                modifier = Modifier.weight(1f),
            )
            TextAction("Select the rest", onSelectRest, filled = false)
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            // The suggestion comes first, so it is always on screen.
            items(listOf(group.best) + group.extras, key = { it.id }) { photo ->
                PhotoTile(
                    photo = photo,
                    onClick = { onToggle(photo.id) },
                    selected = photo.id in picked,
                    modifier = Modifier.size(112.dp),
                ) {
                    if (photo.id == group.best.id) {
                        Box(Modifier.size(112.dp)) {
                            Text(
                                "Keep",
                                style = Type.label,
                                color = Theme.colors.keep,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .background(Theme.colors.background.copy(alpha = 0.9f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
