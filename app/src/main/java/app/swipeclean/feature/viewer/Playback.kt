package app.swipeclean.feature.viewer

import android.content.ContentResolver
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import com.composeunstyled.Text
import app.swipeclean.ui.theme.Type
import app.swipeclean.core.media.formatDuration
import androidx.media3.exoplayer.SeekParameters
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem as PlayerItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.media3.ui.compose.modifiers.resizeWithContentScale
import androidx.media3.ui.compose.state.rememberPresentationState
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.thumbnail
import app.swipeclean.ui.component.IconAction
import app.swipeclean.ui.theme.Theme
import coil3.compose.AsyncImage
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Volume2
import com.composables.icons.lucide.VolumeX
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** A video: plays by itself while in view, with its controls underneath. Tap to pause. */
@Composable
fun VideoPage(
    video: MediaItem,
    playing: Boolean,
    muted: Boolean,
    onMuted: (Boolean) -> Unit,
    onDoubleTap: () -> Unit,
) {
    var paused by remember { mutableStateOf(false) }
    val doubleTap by rememberUpdatedState(onDoubleTap)
    val player = if (playing) rememberPlayer(video.uri, loop = true, muted = muted) else null
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.weight(1f).fillMaxWidth().pointerInput(Unit) {
                detectTapGestures(onTap = { paused = !paused }, onDoubleTap = { doubleTap() })
            },
            contentAlignment = Alignment.Center,
        ) {
            // The poster shows until the first frame is ready, and on the neighbouring pages.
            AsyncImage(video.thumbnail, "Video", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            if (player != null) Surface(player)
        }
        // The space is kept on the neighbouring pages so the picture does not jump.
        Box(Modifier.fillMaxWidth().height(56.dp)) {
            if (player != null) Controls(player, video.durationMillis, paused, { paused = it }, muted, onMuted)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun Controls(
    player: ExoPlayer,
    durationMillis: Long,
    paused: Boolean,
    onPaused: (Boolean) -> Unit,
    muted: Boolean,
    onMuted: (Boolean) -> Unit,
) {
    var position by remember(player) { mutableLongStateOf(0L) }
    // Where the finger is while dragging the timeline.
    var scrub by remember(player) { mutableStateOf<Float?>(null) }
    LaunchedEffect(player, paused, scrub != null) { player.playWhenReady = !paused && scrub == null }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { onPaused(true) }
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition
            delay(100)
        }
    }
    val length = durationMillis.coerceAtLeast(1)
    val shown = scrub?.let { (it * length).toLong() } ?: position
    Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(if (paused) Lucide.Play else Lucide.Pause, if (paused) "Play" else "Pause", { onPaused(!paused) })
        Text(formatDuration(shown), style = Type.counter)
        SeekBar(
            fraction = (shown.toFloat() / length).coerceIn(0f, 1f),
            onScrub = {
                // Jumps between key frames while dragging, which keeps up with the finger.
                player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                scrub = it
                player.seekTo((it * length).toLong())
            },
            onDone = {
                scrub?.let {
                    player.setSeekParameters(SeekParameters.EXACT)
                    position = (it * length).toLong()
                    player.seekTo(position)
                }
                scrub = null
            },
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        Text(formatDuration(durationMillis), style = Type.counter, color = Theme.colors.muted)
        SoundButton(muted, onMuted, Theme.colors.text)
    }
}

/** Drag or tap to move through a video. It keeps the touch, so nothing else pages or swipes. */
@Composable
private fun SeekBar(fraction: Float, onScrub: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val scrub by rememberUpdatedState(onScrub)
    val done by rememberUpdatedState(onDone)
    val track = Theme.colors.muted.copy(alpha = 0.35f)
    val accent = Theme.colors.accent
    Canvas(
        modifier
            .height(48.dp)
            .testTag("timeline")
            .semantics {
                contentDescription = "Timeline"
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                setProgress {
                    scrub(it.coerceIn(0f, 1f))
                    done()
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    fun move(x: Float) = scrub((x / size.width).coerceIn(0f, 1f))
                    val down = awaitFirstDown()
                    down.consume()
                    move(down.position.x)
                    drag(down.id) {
                        it.consume()
                        move(it.position.x)
                    }
                    done()
                }
            },
    ) {
        val y = size.height / 2
        val x = size.width * fraction
        drawLine(track, Offset(0f, y), Offset(size.width, y), 4.dp.toPx(), StrokeCap.Round)
        drawLine(accent, Offset(0f, y), Offset(x, y), 4.dp.toPx(), StrokeCap.Round)
        drawCircle(accent, 8.dp.toPx(), Offset(x, y))
    }
}

/**
 * The moving part of a motion photo, over the still. Plays once, then gives the still back.
 * Shows nothing for an ordinary picture.
 */
@Composable
fun BoxScope.MotionPhoto(photo: MediaItem, muted: Boolean, onMuted: (Boolean) -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val moves by produceState(false, photo.id, photo.modifiedAt) {
        value = withContext(Dispatchers.IO) { isMotionPhoto(resolver, photo) }
    }
    if (!moves) return
    // Counts up to play it again.
    var round by remember { mutableIntStateOf(0) }
    var over by remember { mutableStateOf(false) }
    val player = rememberPlayer(photo.uri, loop = false, muted = muted)
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) over = true
            }

            // Not every file that claims to move can be played. The still stays.
            override fun onPlayerError(error: PlaybackException) {
                over = true
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(round) {
        if (round > 0) {
            over = false
            player.seekTo(0)
            player.play()
        }
    }
    if (!over) Surface(player)
    Control(Modifier.align(Alignment.BottomStart)) {
        IconAction(Lucide.Play, "Play motion photo", { round++ }, tint = Color.White)
    }
    Control(Modifier.align(Alignment.BottomEnd)) { SoundButton(muted, onMuted) }
}

/** Looks for the marker cameras write into a picture that carries a video. */
private fun isMotionPhoto(resolver: ContentResolver, photo: MediaItem): Boolean = runCatching {
    val head = resolver.openInputStream(photo.uri)?.use { input ->
        val bytes = ByteArray(256 * 1024)
        var read = 0
        while (read < bytes.size) {
            val n = input.read(bytes, read, bytes.size - read)
            if (n < 0) break
            read += n
        }
        String(bytes, 0, read, Charsets.ISO_8859_1)
    } ?: return@runCatching false
    listOf("MotionPhoto=\"1\"", "MotionPhoto>1<", "MicroVideo=\"1\"", "MicroVideo>1<").any { it in head }
}.getOrDefault(false)

@Composable
private fun rememberPlayer(uri: Uri, loop: Boolean, muted: Boolean): ExoPlayer {
    val context = LocalContext.current
    val player = remember(uri) {
        // If the phone's first choice of decoder fails on a file, try the next one.
        val renderers = DefaultRenderersFactory(context).setEnableDecoderFallback(true)
        ExoPlayer.Builder(context, renderers).build().apply {
            setMediaItem(PlayerItem.fromUri(uri))
            repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            playWhenReady = true
            prepare()
        }
    }
    LaunchedEffect(player, muted) { player.volume = if (muted) 0f else 1f }
    DisposableEffect(player) { onDispose { player.release() } }
    return player
}

/** A texture, so the swipe can move and tint it like a picture. */
@OptIn(UnstableApi::class)
@Composable
private fun Surface(player: Player) {
    val presentation = rememberPresentationState(player)
    PlayerSurface(
        player = player,
        surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
        modifier = Modifier.fillMaxSize().resizeWithContentScale(ContentScale.Fit, presentation.videoSizeDp),
    )
}

@Composable
private fun SoundButton(muted: Boolean, onMuted: (Boolean) -> Unit, tint: Color = Color.White) {
    IconAction(if (muted) Lucide.VolumeX else Lucide.Volume2, if (muted) "Sound on" else "Sound off", { onMuted(!muted) }, tint = tint)
}

/** A dark disc behind a button that sits on top of the picture. */
@Composable
private fun Control(modifier: Modifier, content: @Composable () -> Unit) {
    Box(modifier.padding(12.dp).background(Color.Black.copy(alpha = 0.55f), androidx.compose.foundation.shape.CircleShape)) {
        content()
    }
}
