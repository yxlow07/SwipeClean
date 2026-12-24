package app.swipeclean.feature.grid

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
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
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
import kotlinx.coroutines.delay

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
    // Where the menu is open, if it is.
    var menu by remember { mutableStateOf<IntOffset?>(null) }
    var dragged by remember { mutableStateOf(false) }
    val context = LocalContext.current

    // The gesture handlers live as long as the grid, so they read through these.
    val shown by rememberUpdatedState(photos)
    val cols by rememberUpdatedState(columns)
    // Where a drag started, and what was selected before it.
    var anchor by remember { mutableStateOf<Int?>(null) }
    var before by remember { mutableStateOf(emptySet<Long>()) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var scrollSpeed by remember { mutableFloatStateOf(0f) }
    val haptics = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { 64.dp.toPx() }

    fun extend() {
        val from = anchor ?: return
        val to = state.indexAt(finger) ?: return
        val range = minOf(from, to)..maxOf(from, to)
        selected = before + range.mapNotNull { shown.getOrNull(it)?.id }
    }
    // Holding the finger near the top or bottom scrolls, taking in more as it goes.
    LaunchedEffect(scrollSpeed) {
        while (scrollSpeed != 0f) {
            state.scrollBy(scrollSpeed)
            extend()
            delay(16)
        }
    }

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
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = state,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("grid")
                    .pinchColumns { step -> onColumns((cols + step).coerceIn(GRID_COLUMNS)) }
                    .selectByDrag(
                        onTap = { point ->
                            state.indexAt(point)?.let(shown::getOrNull)?.let { photo ->
                                when {
                                    selected.isEmpty() -> onOpen(photo)
                                    photo.id in selected -> selected -= photo.id
                                    else -> selected += photo.id
                                }
                            }
                        },
                        onStart = { point ->
                            state.indexAt(point)?.let { index ->
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                anchor = index
                                before = selected
                                dragged = false
                                finger = point
                                extend()
                            }
                        },
                        onDrag = { point ->
                            if (state.indexAt(point) != anchor) dragged = true
                            finger = point
                            extend()
                            val height = state.layoutInfo.viewportSize.height
                            scrollSpeed = when {
                                anchor == null -> 0f
                                point.y < edge -> -(edge - point.y) / 4
                                point.y > height - edge -> (point.y - height + edge) / 4
                                else -> 0f
                            }
                        },
                        onEnd = {
                            // Held and let go without dragging: show what can be done.
                            if (anchor != null && !dragged) menu = finger.round()
                            anchor = null
                            scrollSpeed = 0f
                        },
                    ),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(photos, key = { it.id }, contentType = { "photo" }) { photo ->
                    PhotoTile(
                        photo,
                        onClick = null,
                        selected = photo.id in selected,
                        modifier = Modifier
                            .animateItem()
                            .aspectRatio(1f)
                            // Touch is handled by the grid; this is for screen readers.
                            .semantics {
                                onClick("Open") { onOpen(photo); true }
                                onLongClick("Select") { selected += photo.id; true }
                            },
                    )
                }
            }
            menu?.let { at ->
                val chosen = photos.filter { it.id in selected }
                // Opened by this hold alone: closing the menu puts things back.
                val fresh = before.isEmpty()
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
