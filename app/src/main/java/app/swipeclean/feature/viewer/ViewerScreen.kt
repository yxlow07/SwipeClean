package app.swipeclean.feature.viewer

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.swipeclean.core.media.Detail
import app.swipeclean.core.media.LIKED_ALBUM
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.details
import app.swipeclean.core.media.filePath
import app.swipeclean.core.media.formatSize
import app.swipeclean.core.media.thumbnailKey
import app.swipeclean.ui.component.BinButton
import app.swipeclean.ui.component.IconAction
import app.swipeclean.ui.component.MenuAction
import app.swipeclean.ui.component.Message
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.component.controlShape
import app.swipeclean.ui.component.share
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import coil3.request.ImageRequest
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.Info
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Share2
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.UserPlus
import com.composeunstyled.Text
import com.composeunstyled.UnstyledButton
import com.composeunstyled.UnstyledIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.saket.telephoto.zoomable.DoubleClickToZoomListener
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState

/** Shares of the screen height. Up bins once half the photo is gone; a quick flick also counts. */
private const val BIN_DISTANCE = 0.5f
private const val FLICK_DISTANCE = 0.1f
private const val CLOSE_DISTANCE = 0.2f
private const val SWIPE_VELOCITY = 1800f
private const val MAX_TINT = 0.65f

@Composable
fun ViewerScreen(
    photos: List<MediaItem>,
    startId: Long,
    canUndo: Boolean,
    onBin: (MediaItem) -> Unit,
    onUndo: () -> Long?,
    onViewed: (Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    liked: Set<Long> = emptySet(),
    onLike: (MediaItem) -> Unit = {},
    /** Who is in a photo, to show above it. */
    namesOf: (MediaItem) -> String = { "" },
    onTag: (MediaItem) -> Unit = {},
    /** More actions for a photo, in a row of their own, such as those for the person being viewed. */
    moreActions: (MediaItem) -> List<MenuAction> = { emptyList() },
) {
    val current by rememberUpdatedState(photos)
    val pager = rememberPagerState(
        initialPage = photos.indexOfFirst { it.id == startId }.coerceAtLeast(0),
    ) { current.size }
    // Sound stays as the user last set it while they browse. Off to begin with.
    var muted by remember { mutableStateOf(true) }
    // Set after undo, so the restored photo is shown once it is back in the list.
    var focus by remember { mutableLongStateOf(-1L) }
    // Whether the action bar is down. It always acts on the photo in view.
    var actions by remember { mutableStateOf(false) }
    // Whether the bar also shows what the file says about itself.
    var info by remember { mutableStateOf(false) }
    if (!actions) info = false
    BackHandler(actions) { actions = false }
    val context = LocalContext.current

    LaunchedEffect(photos, focus) {
        val index = photos.indexOfFirst { it.id == focus }
        if (index >= 0) {
            pager.scrollToPage(index)
            focus = -1L
        }
    }
    val shown = photos.getOrNull(pager.currentPage)
    LaunchedEffect(shown?.id) { shown?.let { onViewed(it.id) } }

    Column(modifier.fillMaxSize()) {
        val photo = shown
        Box(Modifier.fillMaxWidth().heightIn(min = 64.dp).zIndex(1f).background(Theme.colors.background)) {
            IconAction(Lucide.ArrowLeft, "Back", onClose, Modifier.align(Alignment.CenterStart).padding(start = 4.dp))
            if (photo != null) {
                Row(
                    Modifier.align(Alignment.CenterStart).padding(start = 56.dp, end = 96.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconAction(Lucide.UserPlus, "Tag people", { onTag(photo) })
                    Text(namesOf(photo), style = Type.label, color = Theme.colors.muted, maxLines = 2)
                }
                Row(Modifier.align(Alignment.CenterEnd).padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (photo.id in liked || photo.bucketName == LIKED_ALBUM) {
                        UnstyledIcon(Lucide.Heart, contentDescription = "Liked", tint = Theme.colors.bin, modifier = Modifier.padding(end = 12.dp))
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${pager.currentPage.coerceAtMost(photos.lastIndex) + 1} of ${photos.size}", style = Type.counter)
                        Text(formatSize(photo.sizeBytes), style = Type.counter, color = Theme.colors.muted)
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        Box(Modifier.fillMaxSize().padding(vertical = 12.dp)) {
            if (photos.isEmpty()) {
                Message("Nothing left here", "Every photo in this album is in the bin.", action = "Back", onAction = onClose)
            } else {
                HorizontalPager(
                    state = pager,
                    key = { current[it].id },
                    // Keeps the neighbours decoded, so the next photo is ready when you get there.
                    beyondViewportPageCount = 1,
                    pageSpacing = 12.dp,
                    modifier = Modifier.fillMaxSize().testTag("viewer"),
                ) { page ->
                    val item = current.getOrNull(page) ?: return@HorizontalPager
                    SwipeablePhoto(
                        photo = item,
                        onBin = { onBin(item) },
                        liked = item.id in liked || item.bucketName == LIKED_ALBUM,
                        onLike = { onLike(item) },
                        // Pulling down again, or pushing up, puts the bar away.
                        onDown = { actions = !actions },
                        barOpen = actions,
                        onDismissBar = { actions = false },
                        // Only the page in view plays.
                        playing = page == pager.settledPage,
                        muted = muted,
                        onMuted = { muted = it },
                    )
                }
            }
        }
            // Over the top of the photo and not above it, so the photo does not move.
            if (actions && photo != null) {
                val isLiked = photo.id in liked || photo.bucketName == LIKED_ALBUM
                fun act(run: () -> Unit) = {
                    actions = false
                    run()
                }
                Column(Modifier.fillMaxWidth().zIndex(1f).background(Theme.colors.background).testTag("actions")) {
                    val more = moreActions(photo)
                    if (more.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().height(68.dp).padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            more.forEach { BarAction(it.label, it.icon, onClick = act(it.onClick)) }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().height(68.dp).padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        BarAction("Tag people", Lucide.UserPlus, onClick = act { onTag(photo) })
                        BarAction(if (isLiked) "Unlike" else "Like", Lucide.Heart, onClick = act { onLike(photo) })
                        BarAction("Info", Lucide.Info) { info = !info }
                        BarAction("Share", Lucide.Share2, onClick = act { context.share(listOf(photo)) })
                        BarAction("Move to bin", Lucide.Trash2, Theme.colors.bin, onClick = act { onBin(photo) })
                        BarAction("Back to album", Lucide.ArrowLeft, onClick = act(onClose))
                    }
                    Location(photo)
                    if (info) Details(photo)
                }
            }
        }
        Box(Modifier.fillMaxWidth().heightIn(min = 72.dp)) {
            if (photos.isNotEmpty()) {
                BinButton({ shown?.let(onBin) }, Modifier.align(Alignment.BottomCenter))
            }
            if (canUndo) {
                TextAction("Undo", { focus = onUndo() ?: -1L }, Modifier.align(Alignment.TopEnd).padding(end = 4.dp), filled = false)
            }
        }
    }
}

/** What the file says about itself, scrolling if the screen is too short for it all. */
@Composable
private fun Details(photo: MediaItem) {
    val resolver = LocalContext.current.contentResolver
    val details by produceState(emptyList<Detail>(), photo.id, photo.modifiedAt) {
        value = withContext(Dispatchers.IO) { resolver.details(photo) }
    }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        details.forEach {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(it.label, style = Type.label, color = Theme.colors.muted, modifier = Modifier.width(104.dp))
                Text(it.value, style = Type.label, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Which album a photo is in, and where its file is. */
@Composable
private fun Location(photo: MediaItem) {
    val resolver = LocalContext.current.contentResolver
    // Asked for when shown: keeping every path in memory would be wasted on the few ever read.
    val path by produceState("", photo.id) {
        value = withContext(Dispatchers.IO) { resolver.filePath(photo.uri) }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(photo.bucketName, style = Type.label, maxLines = 1)
        Text(path, style = Type.counter, color = Theme.colors.muted)
    }
}

@Composable
private fun RowScope.BarAction(
    label: String,
    icon: ImageVector,
    color: Color = Theme.colors.text,
    onClick: () -> Unit,
) {
    UnstyledButton(
        onClick = onClick,
        modifier = Modifier.weight(1f).fillMaxHeight().clip(controlShape).background(Theme.colors.control),
        contentPadding = PaddingValues(horizontal = 2.dp),
        indication = LocalIndication.current,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            UnstyledIcon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = color)
            Text(label, style = Type.label.copy(fontSize = 11.sp), color = color, textAlign = TextAlign.Center, maxLines = 2)
        }
    }
}

@Composable
private fun SwipeablePhoto(
    photo: MediaItem,
    liked: Boolean,
    onBin: () -> Unit,
    onLike: () -> Unit,
    onDown: () -> Unit,
    barOpen: Boolean,
    onDismissBar: () -> Unit,
    playing: Boolean,
    muted: Boolean,
    onMuted: (Boolean) -> Unit,
) {
    // A heart that appears briefly after a double tap.
    val heart = remember { Animatable(0f) }
    val isLiked by rememberUpdatedState(liked)
    val barShown by rememberUpdatedState(barOpen)
    val like by rememberUpdatedState(onLike)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var offset by remember { mutableFloatStateOf(0f) }
    val tint = Theme.colors.bin
    val zoomable = rememberZoomableState()
    val image = rememberZoomableImageState(zoomable)
    val zoomed = (zoomable.zoomFraction ?: 0f) > 0.01f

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
        fun likeWithHeart() {
            val adding = !isLiked
            like()
            if (adding) scope.launch {
                heart.animateTo(1f, tween(150))
                heart.animateTo(0f, tween(250, delayMillis = 250))
            }
        }
        // The swipe and the tint belong to the page, whatever is on it.
        Box(
            Modifier
                .fillMaxSize()
                .draggable(
                    orientation = Orientation.Vertical,
                    enabled = photo.isVideo || !zoomed,
                    state = rememberDraggableState { delta ->
                        offset += delta
                    },
                    onDragStopped = { velocity ->
                        val up = offset < -height * BIN_DISTANCE ||
                            (velocity < -SWIPE_VELOCITY && offset < -height * FLICK_DISTANCE)
                        val down = offset > height * CLOSE_DISTANCE || (velocity > SWIPE_VELOCITY && offset > 0)
                        when {
                            // With the bar down, a push up only puts it away.
                            barShown && offset < 0 -> {
                                onDismissBar()
                                animate(offset, 0f) { value, _ -> offset = value }
                            }
                            up -> {
                                animate(offset, -height, animationSpec = tween(180)) { value, _ -> offset = value }
                                onBin()
                            }
                            down -> {
                                onDown()
                                animate(offset, 0f) { value, _ -> offset = value }
                            }
                            else -> animate(offset, 0f) { value, _ -> offset = value }
                        }
                    },
                )
                // Straight up and down, in its own layer so the tint covers the photo only.
                .graphicsLayer {
                    translationY = offset
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                // Reddens as it goes up, fully once letting go would bin it.
                .drawWithContent {
                    drawContent()
                    val progress = (-offset / (height * BIN_DISTANCE)).coerceIn(0f, 1f)
                    if (progress > 0f) drawRect(tint, alpha = progress * MAX_TINT, blendMode = BlendMode.SrcAtop)
                },
        ) {
            if (photo.isVideo) {
                VideoPage(photo, playing, muted, onMuted, onDoubleTap = ::likeWithHeart)
            } else {
                ZoomableAsyncImage(
                    model = remember(photo.id, photo.modifiedAt) {
                        ImageRequest.Builder(context)
                            .data(photo.uri)
                            .placeholderMemoryCacheKey(thumbnailKey(photo.id, photo.modifiedAt))
                            .build()
                    },
                    contentDescription = "Photo",
                    state = image,
                    // Double tap likes. Zoomed in, it zooms back out; pinching still zooms.
                    onDoubleClick = remember {
                        DoubleClickToZoomListener { state, _ ->
                            if ((state.zoomFraction ?: 0f) > 0.01f) state.resetZoom() else likeWithHeart()
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                if (playing && !zoomed) MotionPhoto(photo, muted, onMuted)
            }
        }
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
