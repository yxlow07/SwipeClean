package app.swipeclean.feature.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import com.composeunstyled.UnstyledButton
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.LocalIndication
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.swipeclean.core.media.LIKED_ALBUM
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.formatSize
import app.swipeclean.core.media.thumbnailKey
import app.swipeclean.ui.component.IconAction
import app.swipeclean.ui.component.Message
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import coil3.request.ImageRequest
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Trash2
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import kotlinx.coroutines.launch
import me.saket.telephoto.zoomable.DoubleClickToZoomListener
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState

/** Shares of the screen height. Up bins once half the photo is gone; a quick flick also counts. */
private const val BIN_DISTANCE = 0.5f
private const val FLICK_DISTANCE = 0.1f
private const val CLOSE_DISTANCE = 0.2f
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
    liked: Set<Long> = emptySet(),
    onLike: (MediaItem) -> Unit = {},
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
                    liked = photo.id in liked || photo.bucketName == LIKED_ALBUM,
                    onLike = { onLike(photo) },
                    onDown = onClose,
                    onTap = { chrome = !chrome },
                )
            }
        }

        AnimatedVisibility(chrome, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
            // Keeps the text readable when a zoomed photo runs underneath.
            Box(Modifier.fillMaxWidth().background(Theme.colors.background.copy(alpha = 0.8f)).heightIn(min = 72.dp)) {
                IconAction(Lucide.ArrowLeft, "Back", onClose, Modifier.align(Alignment.CenterStart).padding(start = 4.dp))
                BinDome(stagedCount, stagedBytes, Modifier.align(Alignment.TopCenter))
                if (shown != null) {
                    Column(Modifier.align(Alignment.CenterEnd).padding(end = 16.dp), horizontalAlignment = Alignment.End) {
                        Text("${pager.currentPage.coerceAtMost(photos.lastIndex) + 1} of ${photos.size}", style = Type.counter)
                        Text(formatSize(shown.sizeBytes), style = Type.counter, color = Theme.colors.muted)
                    }
                }
            }
        }
        AnimatedVisibility(chrome && photos.isNotEmpty(), Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxWidth()) {
                shown?.let { photo ->
                    val isLiked = photo.id in liked || photo.bucketName == LIKED_ALBUM
                    TextAction(
                        if (isLiked) "Liked" else "Like",
                        { onLike(photo) },
                        Modifier.align(Alignment.CenterStart).padding(start = 16.dp),
                        filled = isLiked,
                    )
                }
                BinButton({ shown?.let(onBin) }, Modifier.align(Alignment.BottomCenter))
                if (canUndo) {
                    TextAction("Undo", { focus = onUndo() ?: -1L }, Modifier.align(Alignment.CenterEnd).padding(end = 16.dp), filled = false)
                }
            }
        }
    }
}

/** A half circle rising from the bottom edge. */
@Composable
private fun BinButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    UnstyledButton(
        onClick = onClick,
        modifier = modifier
            .size(width = 132.dp, height = 68.dp)
            .clip(RoundedCornerShape(topStart = 66.dp, topEnd = 66.dp))
            .background(Theme.colors.bin),
        indication = LocalIndication.current,
    ) {
        UnstyledIcon(Lucide.Trash2, contentDescription = "Bin", modifier = Modifier.size(28.dp), tint = Theme.colors.onAccent)
    }
}

/**
 * Where swiped photos go: a half circle hanging from the top, with how many are waiting and
 * the space they will free.
 */
@Composable
private fun BinDome(count: Int, bytes: Long, modifier: Modifier = Modifier) {
    Column(
        modifier
            .size(width = 132.dp, height = 68.dp)
            .background(Theme.colors.bin, RoundedCornerShape(bottomStart = 66.dp, bottomEnd = 66.dp)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        UnstyledIcon(Lucide.Trash2, contentDescription = "In the bin", tint = Theme.colors.onAccent)
        if (count > 0) Text("$count, ${formatSize(bytes)}", style = Type.counter, color = Theme.colors.onAccent)
    }
}

@Composable
private fun SwipeablePhoto(
    photo: MediaItem,
    liked: Boolean,
    onBin: () -> Unit,
    onLike: () -> Unit,
    onDown: () -> Unit,
    onTap: () -> Unit,
) {
    // A heart that appears briefly after a double tap.
    val heart = remember { Animatable(0f) }
    val isLiked by rememberUpdatedState(liked)
    val like by rememberUpdatedState(onLike)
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
                customActions = listOf(
                    CustomAccessibilityAction("Move to bin") { onBin(); true },
                    CustomAccessibilityAction("Like") { onLike(); true },
                )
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
            // Double tap likes. Zoomed in, it zooms back out; pinching still zooms.
            onDoubleClick = remember {
                DoubleClickToZoomListener { state, _ ->
                    if ((state.zoomFraction ?: 0f) > 0.01f) {
                        state.resetZoom()
                    } else {
                        val adding = !isLiked
                        like()
                        if (adding) scope.launch {
                            heart.animateTo(1f, tween(150))
                            heart.animateTo(0f, tween(250, delayMillis = 250))
                        }
                    }
                }
            },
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
                        val up = offset.value < -height * BIN_DISTANCE ||
                            (velocity < -SWIPE_VELOCITY && offset.value < -height * FLICK_DISTANCE)
                        val down = offset.value > height * CLOSE_DISTANCE || (velocity > SWIPE_VELOCITY && offset.value > 0)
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
                    // Straight up and down. It fades once letting go would bin it.
                    translationY = offset.value
                    alpha = if (offset.value < -height * BIN_DISTANCE) 0.4f else 1f
                },
        )
        UnstyledIcon(
            Lucide.Heart,
            contentDescription = null,
            tint = Theme.colors.bin,
            modifier = Modifier.align(Alignment.Center).size(96.dp).graphicsLayer {
                alpha = heart.value
                scaleX = 0.6f + heart.value * 0.4f
                scaleY = scaleX
            },
        )
    }
}
