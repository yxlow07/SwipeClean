package app.swipeclean.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.swipeclean.core.media.photoCount
import app.swipeclean.core.search.IndexProgress
import app.swipeclean.core.search.speed
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import com.composeunstyled.Text

@Composable
fun IndexSection(state: IndexState, onStart: () -> Unit, onPause: () -> Unit, modifier: Modifier = Modifier) {
    val progress = state.progress.takeIf { state.on }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Search", style = Type.title)
        Text(describe(state), color = Theme.colors.muted)
        val total = progress?.total
        if (progress != null && total != null && total > 0) ProgressLine(progress.done.toFloat() / total)
        if (progress != null) {
            TextAction("Pause indexing", onPause, Modifier.fillMaxWidth(), filled = false)
        } else {
            TextAction(if (state.looked == 0) "Index photos" else "Index new photos", onStart, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ProgressLine(fraction: Float) {
    Box(
        Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Theme.colors.control)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) },
    ) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Theme.colors.accent))
    }
}

private fun describe(state: IndexState): String {
    val progress = state.progress
    return when {
        state.on && progress != null -> describe(progress)
        state.looked == 0 -> "Index your photos to search what is in them. It runs on this phone and takes a few hours the first time."
        else -> "${photoCount(state.looked)} searchable by picture, ${photoCount(state.read)} by text."
    }
}

private fun describe(progress: IndexProgress): String {
    val total = progress.total ?: return "Waiting to start."
    val doing = if (progress.readingText) "Reading text" else "Looking at photos"
    val rate = progress.photosPerSecond?.let { " at ${speed(it)}" }.orEmpty()
    return "$doing: ${progress.done} of $total$rate. You can leave the app."
}
