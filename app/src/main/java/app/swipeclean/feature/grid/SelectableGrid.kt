package app.swipeclean.feature.grid

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round

/**
 * A grid of square tiles: tap to open, hold and drag to select a range, pinch to resize.
 * [onHold] reports a tile held and let go without dragging, where it was, and whether
 * nothing else was selected before.
 */
@Composable
fun <T> SelectableGrid(
    items: List<T>,
    key: (T) -> Long,
    state: LazyGridState,
    columns: Int,
    onColumns: (Int) -> Unit,
    selected: Set<Long>,
    onSelected: (Set<Long>) -> Unit,
    onOpen: (T) -> Unit,
    onHold: (at: IntOffset, fresh: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** Width to height of each tile. */
    ratio: Float = 1f,
    tile: @Composable (item: T, selected: Boolean, modifier: Modifier) -> Unit,
) {
    // The gesture handlers live as long as the grid, so they read through these.
    val shown by rememberUpdatedState(items)
    val cols by rememberUpdatedState(columns)
    val chosen by rememberUpdatedState(selected)
    val select by rememberUpdatedState(onSelected)
    val open by rememberUpdatedState(onOpen)
    val hold by rememberUpdatedState(onHold)
    val resize by rememberUpdatedState(onColumns)
    // Where a drag started, and what was selected before it.
    var anchor by remember { mutableStateOf<Int?>(null) }
    var before by remember { mutableStateOf(emptySet<Long>()) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var dragged by remember { mutableStateOf(false) }
    var scrollSpeed by remember { mutableFloatStateOf(0f) }
    val haptics = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { 96.dp.toPx() }
    val fastest = with(LocalDensity.current) { 16.dp.toPx() }

    fun extend() {
        val from = anchor ?: return
        val to = state.indexAt(finger) ?: return
        val range = minOf(from, to)..maxOf(from, to)
        select(before + range.mapNotNull { shown.getOrNull(it)?.let(key) })
    }
    // Holding the finger near the top or bottom scrolls, taking in more as it goes.
    LaunchedEffect(scrollSpeed) {
        while (scrollSpeed != 0f) {
            withFrameNanos {}
            state.scrollBy(scrollSpeed)
            extend()
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = state,
        modifier = modifier
            .fillMaxSize()
            .testTag("grid")
            .pinchColumns { step -> resize((cols + step).coerceIn(GRID_COLUMNS)) }
            .selectByDrag(
                onTap = { point ->
                    state.indexAt(point)?.let(shown::getOrNull)?.let { item ->
                        val id = key(item)
                        when {
                            chosen.isEmpty() -> open(item)
                            id in chosen -> select(chosen - id)
                            else -> select(chosen + id)
                        }
                    }
                },
                onStart = { point ->
                    state.indexAt(point)?.let { index ->
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        anchor = index
                        before = chosen
                        dragged = false
                        finger = point
                        extend()
                    }
                },
                onDrag = { point ->
                    if (state.indexAt(point) != anchor) dragged = true
                    finger = point
                    extend()
                    scrollSpeed = if (anchor == null) 0f
                    else edgeScroll(point.y, state.layoutInfo.viewportSize.height, edge, fastest)
                },
                onEnd = {
                    // Held and let go without dragging: show what can be done.
                    if (anchor != null && !dragged) hold(finger.round(), before.isEmpty())
                    anchor = null
                    scrollSpeed = 0f
                },
                onCancel = {
                    anchor = null
                    scrollSpeed = 0f
                },
            ),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(shown, key = { key(it) }, contentType = { "tile" }) { item ->
            val id = key(item)
            tile(
                item,
                id in selected,
                Modifier
                    .animateItem()
                    .aspectRatio(ratio)
                    // Touch is handled by the grid; this is for screen readers.
                    .semantics {
                        onClick("Open") { open(item); true }
                        onLongClick("Select") { select(chosen + id); true }
                    },
            )
        }
    }
}
