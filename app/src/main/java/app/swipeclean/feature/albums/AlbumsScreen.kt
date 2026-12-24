package app.swipeclean.feature.albums

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.testTag
import app.swipeclean.feature.grid.pinchColumns
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.Share2
import com.composables.icons.lucide.Maximize2
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Images
import app.swipeclean.ui.component.MenuAction
import app.swipeclean.ui.component.ContextMenu
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.swipeclean.core.media.Album
import app.swipeclean.core.media.formatSize
import app.swipeclean.core.media.itemCount
import app.swipeclean.core.media.thumbnail
import app.swipeclean.ui.component.controlShape
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import coil3.compose.AsyncImage
import com.composeunstyled.Text

val ALBUM_COLUMNS = 2..5

@Composable
fun AlbumGrid(
    albums: List<Album>,
    columns: Int,
    onColumns: (Int) -> Unit,
    onOpen: (Album) -> Unit,
    onFindSimilar: (Album) -> Unit,
    onShare: (Album) -> Unit,
    onBin: (Album) -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuFor by remember { mutableStateOf<Long?>(null) }
    val haptics = LocalHapticFeedback.current
    // The gesture is set up once, so it reads the current values through these.
    val count by rememberUpdatedState(columns)
    val resize by rememberUpdatedState(onColumns)
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        modifier = modifier
            .fillMaxSize()
            .testTag("albums")
            .pinchColumns { step -> resize((count + step).coerceIn(ALBUM_COLUMNS)) },
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        items(albums, key = { it.id }) { album ->
            // Not clipped as a whole: the rounded corner would cut into the text below the cover.
            Column(
                Modifier.combinedClickable(
                    onLongClickLabel = "Album actions",
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuFor = album.id
                    },
                    onClick = { onOpen(album) },
                ),
            ) {
                AsyncImage(
                    model = album.cover.thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(controlShape),
                )
                Text(album.name, style = Type.body, maxLines = 1, modifier = Modifier.padding(top = 8.dp))
                Text(
                    "${itemCount(album.count, album.hasVideo)}, ${formatSize(album.sizeBytes)}",
                    style = Type.label,
                    color = Theme.colors.muted,
                    maxLines = 1,
                )
                if (menuFor == album.id) {
                    ContextMenu(
                        listOf(
                            MenuAction("Open", Lucide.Maximize2) { onOpen(album) },
                            MenuAction("Find similar", Lucide.Images) { onFindSimilar(album) },
                            MenuAction("Share all", Lucide.Share2) { onShare(album) },
                            MenuAction(
                                "Move all to bin",
                                Lucide.Trash2,
                                destructive = true,
                                confirm = "Tap again to bin ${itemCount(album.count, album.hasVideo)}",
                            ) { onBin(album) },
                        ),
                        onDismiss = { menuFor = null },
                    )
                }
            }
        }
    }
}
