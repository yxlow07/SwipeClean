package app.swipeclean.feature.grid

import com.composables.icons.lucide.UserPlus
import androidx.activity.compose.BackHandler
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.Share2
import com.composables.icons.lucide.Maximize2
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.Check
import app.swipeclean.ui.component.share
import app.swipeclean.ui.component.MenuAction
import app.swipeclean.ui.component.ContextMenu
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.SortOrder
import app.swipeclean.core.media.formatSize
import app.swipeclean.core.media.itemCount
import app.swipeclean.ui.component.BinButton
import app.swipeclean.ui.component.Choice
import app.swipeclean.ui.component.PhotoTile
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.component.TopBar

val GRID_COLUMNS = 2..7

@Composable
fun GridScreen(
    title: String,
    photos: List<MediaItem>,
    sort: SortOrder,
    columns: Int,
    scrollTo: Long?,
    canUndo: Boolean,
    onColumns: (Int) -> Unit,
    onSort: (SortOrder) -> Unit,
    onOpen: (MediaItem) -> Unit,
    onBin: (List<MediaItem>) -> Unit,
    onUndo: () -> Unit,
    onFindSimilar: () -> Unit,
    onLike: (List<MediaItem>) -> Unit,
    onTag: (List<MediaItem>) -> Unit,
    /** Set while photos are still being looked at. */
    status: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberLazyGridState()
    // Coming back from the viewer: bring the photo you were looking at into view.
    LaunchedEffect(Unit) {
        val index = photos.indexOfFirst { it.id == scrollTo }
        if (index >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == index }) state.scrollToItem(index)
    }

    var selected by remember { mutableStateOf(emptySet<Long>()) }
    val selecting = selected.isNotEmpty()
    BackHandler(selecting) { selected = emptySet() }
    // Where the menu is open, and whether the hold that opened it started the selection.
    var menu by remember { mutableStateOf<Pair<IntOffset, Boolean>?>(null) }
    val context = LocalContext.current

    Column(modifier) {
        if (selecting) {
            val bytes = photos.sumOf { if (it.id in selected) it.sizeBytes else 0L }
            TopBar("${selected.size} selected", subtitle = formatSize(bytes), onBack = { selected = emptySet() })
        } else {
            TopBar(title, subtitle = status ?: itemCount(photos.size, photos.any { it.isVideo }), onBack = onBack) {
                if (canUndo) TextAction("Undo", onUndo, filled = false)
                TextAction("Find similar", onFindSimilar, filled = false)
            }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SortOrder.entries.forEach { order -> Choice(order.label, order == sort) { onSort(order) } }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            SelectableGrid(
                items = photos,
                key = { it.id },
                state = state,
                columns = columns,
                onColumns = onColumns,
                selected = selected,
                onSelected = { selected = it },
                onOpen = onOpen,
                onHold = { at, fresh -> menu = at to fresh },
            ) { photo, chosen, tileModifier ->
                PhotoTile(photo, onClick = null, selected = chosen, modifier = tileModifier)
            }
            menu?.let { (at, fresh) ->
                val chosen = photos.filter { it.id in selected }
                // Opened by this hold alone: closing the menu puts things back.
                fun close() {
                    menu = null
                    if (fresh) selected = emptySet()
                }
                fun act(run: (List<MediaItem>) -> Unit) = {
                    run(chosen)
                    selected = emptySet()
                }
                ContextMenu(
                    buildList {
                        if (chosen.size == 1) add(MenuAction("Open", Lucide.Maximize2) { onOpen(chosen.single()) })
                        if (fresh) add(MenuAction("Select", Lucide.Check) { selected = chosen.mapTo(HashSet()) { it.id } })
                        add(MenuAction("Like", Lucide.Heart, onClick = act(onLike)))
                        add(MenuAction("Tag people", Lucide.UserPlus, onClick = act(onTag)))
                        add(MenuAction("Share", Lucide.Share2, onClick = act { context.share(it) }))
                        add(MenuAction("Move to bin", Lucide.Trash2, destructive = true, onClick = act(onBin)))
                    },
                    onDismiss = ::close,
                    at = at,
                )
            }
        }
        if (selecting) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                BinButton({
                    onBin(photos.filter { it.id in selected })
                    selected = emptySet()
                })
            }
        }
    }
}
