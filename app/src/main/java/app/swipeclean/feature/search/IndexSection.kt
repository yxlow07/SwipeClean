package app.swipeclean.feature.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.swipeclean.core.media.photoCount
import app.swipeclean.core.search.IndexProgress
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import com.composeunstyled.Text

@Composable
fun IndexSection(state: IndexState, onStart: () -> Unit, onPause: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Search", style = Type.title)
        Text(describe(state), color = Theme.colors.muted)
        if (state.on && state.progress != null) {
            TextAction("Pause indexing", onPause, filled = false)
        } else {
            TextAction(if (state.looked == 0) "Index photos" else "Index new photos", onStart, filled = false)
        }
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
    return "$doing: ${progress.done} of $total. You can leave the app."
}
