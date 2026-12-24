package app.swipeclean.feature.grid

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.SortOrder
import app.swipeclean.core.media.photoCount
import app.swipeclean.core.media.thumbnail
import app.swipeclean.ui.component.Choice
import app.swipeclean.ui.component.TopBar
import app.swipeclean.ui.theme.Theme
import coil3.compose.AsyncImage

private val tileShape = RoundedCornerShape(2.dp)

@Composable
fun GridScreen(
    title: String,
    photos: List<MediaItem>,
    sort: SortOrder,
    scrollTo: Long?,
    onSort: (SortOrder) -> Unit,
    onOpen: (MediaItem) -> Unit,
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
        TopBar(title, subtitle = photoCount(photos.size), onBack = onBack)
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
                AsyncImage(
                    model = photo.thumbnail,
                    contentDescription = "Photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .aspectRatio(1f)
                        .clip(tileShape)
                        .background(Theme.colors.surface)
                        .clickable { onOpen(photo) },
                )
            }
        }
    }
}
