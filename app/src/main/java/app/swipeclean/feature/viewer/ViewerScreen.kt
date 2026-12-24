package app.swipeclean.feature.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.formatSize
import app.swipeclean.core.media.thumbnailKey
import app.swipeclean.ui.component.IconAction
import app.swipeclean.ui.component.Message
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.component.TopBar
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import coil3.request.ImageRequest
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Trash2
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import kotlinx.coroutines.launch
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState

/** How far, as a share of the screen height, or how fast a drag must be to count as a swipe. */
private const val SWIPE_DISTANCE = 0.2f
private const val SWIPE_VELOCITY = 1800f

@Composable
fun ViewerScreen(
    photos: List<MediaItem>,
    startId: Long,
    stagedCount: Int,
    stagedBytes: Long,
    canUndo: Boolean,
    onBin: (MediaItem) -> Unit,
    onUndo: () -> Long?,
    onViewed: (Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current by rememberUpdatedState(photos)
    val pager = rememberPagerState(
        initialPage = photos.indexOfFirst { it.id == startId }.coerceAtLeast(0),
    ) { current.size }
    var chrome by rememberSaveable { mutableStateOf(true) }
    // Set after undo, so the restored photo is shown once it is back in the list.
    var focus by remember { mutableLongStateOf(-1L) }

    LaunchedEffect(photos, focus) {
        val index = photos.indexOfFirst { it.id == focus }
        if (index >= 0) {
            pager.scrollToPage(index)
            focus = -1L
        }
    }
    val shown = photos.getOrNull(pager.currentPage)
    LaunchedEffect(shown?.id) { shown?.let { onViewed(it.id) } }

    Box(modifier.fillMaxSize()) {
        if (photos.isEmpty()) {
            Message("Nothing left here", "Every photo in this album is in the bin.", action = "Back", onAction = onClose)
        } else {
            HorizontalPager(
                state = pager,
                key = { current[it].id },
                // Keeps the neighbours decoded, so the next photo is ready when you get there.
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize().testTag("viewer"),
            ) { page ->
                val photo = current.getOrNull(page) ?: return@HorizontalPager
                SwipeablePhoto(
                    photo = photo,
                    onBin = { onBin(photo) },
                    onDown = onClose,
                    onTap = { chrome = !chrome },
                )
            }
        }

        AnimatedVisibility(chrome, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
            TopBar(
                title = if (photos.isEmpty()) "" else "${pager.currentPage.coerceAtMost(photos.lastIndex) + 1} of ${photos.size}",
                subtitle = shown?.let { formatSize(it.sizeBytes) },
                onBack = onClose,
                // Keeps the text readable when a zoomed photo runs underneath.
                modifier = Modifier.background(Theme.colors.background.copy(alpha = 0.8f)),
            ) {
                if (stagedCount > 0) BinCounter(stagedCount, stagedBytes)
            }
        }
        AnimatedVisibility(chrome && photos.isNotEmpty(), Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            ) {
                TextAction("Bin", { shown?.let(onBin) }, color = Theme.colors.bin)
                if (canUndo) TextAction("Undo", { focus = onUndo() ?: -1L }, filled = false)
            }
        }
    }
}

/** The running total: how many photos are waiting and the space they will free. */
@Composable
private fun BinCounter(count: Int, bytes: Long) {
    Row(Modifier.padding(end = 12.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        UnstyledIcon(Lucide.Trash2, contentDescription = "In the bin", tint = Theme.colors.bin)
        Column(Modifier.padding(start = 8.dp)) {
            Text("$count", style = Type.counter)
            Text(formatSize(bytes), style = Type.counter, color = Theme.colors.muted)
        }
    }
}

@Composable
private fun SwipeablePhoto(photo: MediaItem, onBin: () -> Unit, onDown: () -> Unit, onTap: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val zoomable = rememberZoomableState()
    val image = rememberZoomableImageState(zoomable)
    val zoomed = (zoomable.zoomFraction ?: 0f) > 0.01f
    // Drags that begin here belong to Android's home gesture.
    val homeZone = with(LocalDensity.current) { 40.dp.toPx() }
    var fromHomeZone by remember { mutableStateOf(false) }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .semantics {
                customActions = listOf(CustomAccessibilityAction("Move to bin") { onBin(); true })
            }
    ) {
        val height = constraints.maxHeight.toFloat()
        ZoomableAsyncImage(
            model = remember(photo.id, photo.modifiedAt) {
                ImageRequest.Builder(context)
                    .data(photo.uri)
                    .placeholderMemoryCacheKey(thumbnailKey(photo.id, photo.modifiedAt))
                    .build()
            },
            contentDescription = "Photo",
            state = image,
            onClick = { onTap() },
            modifier = Modifier
                .fillMaxSize()
                .draggable(
                    orientation = Orientation.Vertical,
                    enabled = !zoomed,
                    state = rememberDraggableState { delta ->
                        if (!fromHomeZone) scope.launch { offset.snapTo(offset.value + delta) }
                    },
                    onDragStarted = { start -> fromHomeZone = start.y > height - homeZone },
                    onDragStopped = { velocity ->
                        val up = offset.value < -height * SWIPE_DISTANCE || (velocity < -SWIPE_VELOCITY && offset.value < 0)
                        val down = offset.value > height * SWIPE_DISTANCE || (velocity > SWIPE_VELOCITY && offset.value > 0)
                        when {
                            up -> {
                                offset.animateTo(-height, tween(180))
                                onBin()
                            }
                            down -> onDown()
                            else -> offset.animateTo(0f)
                        }
                    },
                )
                .graphicsLayer {
                    // Swiping up, the photo shrinks towards the bin counter in the top corner.
                    val lift = (-offset.value / height).coerceIn(0f, 1f)
                    translationY = offset.value
                    scaleX = 1f - lift * 0.75f
                    scaleY = scaleX
                    alpha = 1f - lift * 0.6f
                    transformOrigin = TransformOrigin(0.85f, 0f)
                },
        )
    }
}
