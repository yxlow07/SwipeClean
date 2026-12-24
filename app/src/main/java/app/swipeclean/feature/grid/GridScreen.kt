package app.swipeclean.feature.grid

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.SortOrder
import app.swipeclean.core.media.photoCount
import app.swipeclean.ui.component.Choice
import app.swipeclean.ui.component.PhotoTile
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.component.TopBar

@Composable
fun GridScreen(
    title: String,
    photos: List<MediaItem>,
    sort: SortOrder,
    scrollTo: Long?,
    onSort: (SortOrder) -> Unit,
    onOpen: (MediaItem) -> Unit,
    onFindSimilar: () -> Unit,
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
    Column(modifier) {
        TopBar(title, subtitle = status ?: photoCount(photos.size), onBack = onBack) {
            TextAction("Find similar", onFindSimilar, filled = false)
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SortOrder.entries.forEach { order -> Choice(order.label, order == sort) { onSort(order) } }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(112.dp),
            state = state,
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(photos, key = { it.id }, contentType = { "photo" }) { photo ->
                PhotoTile(photo, onClick = { onOpen(photo) }, modifier = Modifier.aspectRatio(1f))
            }
        }
    }
}
