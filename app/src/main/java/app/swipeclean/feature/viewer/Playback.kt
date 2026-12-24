package app.swipeclean.feature.viewer

import android.content.ContentResolver
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.foundation.background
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
import androidx.compose.runtime.mutableFloatStateOf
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

/** A video: plays by itself while in view, tap to pause. */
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
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(onTap = { paused = !paused }, onDoubleTap = { doubleTap() })
        },
    ) {
        // The poster shows until the first frame is ready, and on the neighbouring pages.
        AsyncImage(video.thumbnail, "Video", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        if (playing) {
            val player = rememberPlayer(video.uri, loop = true, muted = muted)
            LaunchedEffect(paused) { player.playWhenReady = !paused }
            LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { paused = true }
            Surface(player)
            var progress by remember { mutableFloatStateOf(0f) }
            LaunchedEffect(player) {
                while (true) {
                    progress = if (player.duration > 0) player.currentPosition.toFloat() / player.duration else 0f
                    delay(100)
                }
            }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).background(Theme.colors.surface)) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(Theme.colors.accent))
            }
            Control(Modifier.align(Alignment.BottomStart)) {
                IconAction(if (paused) Lucide.Play else Lucide.Pause, if (paused) "Play" else "Pause", { paused = !paused }, tint = Color.White)
            }
            Control(Modifier.align(Alignment.BottomEnd)) { SoundButton(muted, onMuted) }
        }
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
private fun SoundButton(muted: Boolean, onMuted: (Boolean) -> Unit) {
    IconAction(if (muted) Lucide.VolumeX else Lucide.Volume2, if (muted) "Sound on" else "Sound off", { onMuted(!muted) }, tint = Color.White)
}

/** A dark disc behind a button that sits on top of the picture. */
@Composable
private fun Control(modifier: Modifier, content: @Composable () -> Unit) {
    Box(modifier.padding(12.dp).background(Color.Black.copy(alpha = 0.55f), androidx.compose.foundation.shape.CircleShape)) {
        content()
    }
}
