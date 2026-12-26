package app.swipeclean.feature.grid

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swipeclean.core.media.LIKED_ALBUM
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.SortOrder
import app.swipeclean.core.media.formatSize
import app.swipeclean.core.media.itemCount
import app.swipeclean.ui.component.BinButton
import app.swipeclean.ui.component.Choice
import app.swipeclean.ui.component.ContextMenu
import app.swipeclean.ui.component.MenuAction
import app.swipeclean.ui.component.PhotoTile
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.component.TopBar
import app.swipeclean.ui.component.share
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Maximize2
import com.composables.icons.lucide.Share2
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.UserPlus
import com.composeunstyled.Text

val GRID_COLUMNS = 2..7

/** Width to height of a tile with a line of names under its photo. */
private const val CAPTIONED_RATIO = 0.82f

@Composable
fun GridScreen(
    title: String,
    photos: List<MediaItem>,
    /** Null where the order is not yours to choose. */
    sort: SortOrder?,
    columns: Int,
    scrollTo: Long?,
    canUndo: Boolean,
    onColumns: (Int) -> Unit,
    onSort: (SortOrder) -> Unit,
    onOpen: (MediaItem) -> Unit,
    onBin: (List<MediaItem>) -> Unit,
    onUndo: () -> Unit,
    onFindSimilar: (() -> Unit)?,
    onLike: (List<MediaItem>) -> Unit,
    onTag: (List<MediaItem>) -> Unit,
    /** Set while photos are still being looked at. */
    status: String?,
    /** Who is in each photo, shown under it. Null unless sorted by person. */
    captions: Map<Long, String>? = null,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** In place of the title bar, while nothing is selected. */
    header: (@Composable () -> Unit)? = null,
    /** Shown where the photos would be when there are none. */
    empty: @Composable () -> Unit = {},
    /** The grid returns to the top when this changes. */
    toTopOn: String = "",
) {
    val state = rememberLazyGridState()
    var shown by rememberSaveable { mutableStateOf(toTopOn) }
    LaunchedEffect(toTopOn) {
        if (toTopOn != shown) state.scrollToItem(0)
        shown = toTopOn
    }
    // Coming back from the viewer: bring the photo you were looking at into view.
    LaunchedEffect(Unit) {
        val index = photos.indexOfFirst { it.id == scrollTo }
        if (index >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == index }) state.scrollToItem(index)
    }

    var selected by remember { mutableStateOf(emptySet<Long>()) }
    val selecting = selected.isNotEmpty()
    // Where the menu is open.
    var menu by remember { mutableStateOf<IntOffset?>(null) }
    BackHandler(selecting) {
        selected = emptySet()
        menu = null
    }
    val context = LocalContext.current

    Column(modifier) {
        if (selecting) {
            val bytes = photos.sumOf { if (it.id in selected) it.sizeBytes else 0L }
            TopBar("${selected.size} selected", subtitle = formatSize(bytes), onBack = { selected = emptySet() })
        } else if (header != null) {
            header()
        } else {
            TopBar(title, subtitle = status ?: itemCount(photos.size, photos.any { it.isVideo }), onBack = onBack) {
                if (canUndo) TextAction("Undo", onUndo, filled = false)
                if (onFindSimilar != null) TextAction("Find similar", onFindSimilar, filled = false)
            }
        }
        if (sort != null) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SortOrder.entries.forEach { order -> Choice(order.label, order == sort) { onSort(order) } }
            }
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
                onHold = { at, _ -> menu = at },
                ratio = if (captions == null) 1f else CAPTIONED_RATIO,
            ) { photo, chosen, tileModifier ->
                if (captions == null) {
                    PhotoTile(photo, onClick = null, selected = chosen, modifier = tileModifier)
                } else {
                    Column(tileModifier) {
                        PhotoTile(photo, onClick = null, selected = chosen, modifier = Modifier.fillMaxWidth().aspectRatio(1f))
                        Text(
                            captions[photo.id].orEmpty(),
                            style = Type.label.copy(fontSize = 11.sp),
                            color = Theme.colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }
            if (photos.isEmpty()) empty()
            menu?.takeIf { selecting }?.let { at ->
                val chosen = photos.filter { it.id in selected }
                fun act(run: (List<MediaItem>) -> Unit) = {
                    run(chosen)
                    selected = emptySet()
                }
                ContextMenu(
                    buildList {
                        if (chosen.size == 1) add(MenuAction("Open", Lucide.Maximize2) { onOpen(chosen.single()) })
                        val liked = chosen.all { it.bucketName == LIKED_ALBUM }
                        add(MenuAction(if (liked) "Unlike" else "Like", Lucide.Heart, onClick = act(onLike)))
                        add(MenuAction("Tag people", Lucide.UserPlus, onClick = act(onTag)))
                        add(MenuAction("Share", Lucide.Share2, onClick = act { context.share(it) }))
                        add(MenuAction("Move to bin", Lucide.Trash2, destructive = true, onClick = act(onBin)))
                    },
                    // The photos stay selected, so that tapping another adds it.
                    onDismiss = { menu = null },
                    at = at,
                    modal = false,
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
