package app.swipeclean.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.swipeclean.SwipeCleanApp
import app.swipeclean.core.data.StorageUse
import app.swipeclean.core.data.Use
import app.swipeclean.core.data.compact
import app.swipeclean.core.data.storageUse
import app.swipeclean.core.media.formatSize
import app.swipeclean.core.search.SearchIndexWorker
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import com.composeunstyled.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Measured(val files: StorageUse, val similar: Long, val search: Long, val faces: Long)

/** Where the app's data goes, and clearing what can be worked out again. */
@Composable
internal fun Storage() {
    val app = LocalContext.current.applicationContext as SwipeCleanApp
    val scope = rememberCoroutineScope()
    var cleared by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val measured by produceState<Measured?>(null, cleared) {
        value = withContext(Dispatchers.IO) {
            val database = app.database
            Measured(storageUse(app), database.features().bytes(), database.search().bytes(), database.faces().bytes())
        }
    }
    fun clear(index: suspend () -> Unit) {
        busy = true
        scope.launch {
            index()
            app.database.compact()
            busy = false
            cleared++
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Storage", style = Type.title)
        val now = measured
        if (now == null) {
            Text("Measuring…", color = Theme.colors.muted)
            return@Column
        }
        now.files.kinds.forEach { UseRow(it) }
        Text(
            "Clearing an index keeps your people, names, tags, likes and bin.",
            color = Theme.colors.muted,
            modifier = Modifier.padding(top = 8.dp),
        )
        IndexRow("Similar photos index", now.similar, "Rebuilt when you next open Similar.", !busy) {
            clear {
                app.indexer.stop()
                app.database.features().clear()
            }
        }
        IndexRow("Search index", now.search, "Indexing stops until you start it again.", !busy) {
            clear {
                app.settings.setSearchOn(false)
                SearchIndexWorker.stop(app)
                app.database.search().clearLooks()
                app.database.search().clearTexts()
            }
        }
        UseRow(Use("Face data (kept)", now.faces))
    }
}

/** Asks twice, as building an index again takes a while. */
@Composable
private fun IndexRow(name: String, bytes: Long, after: String, enabled: Boolean, onClear: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    Column {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(name)
                Text(formatSize(bytes), style = Type.counter, color = Theme.colors.muted)
            }
            if (enabled && bytes > 0) {
                TextAction(
                    if (asking) "Yes, clear" else "Clear",
                    {
                        if (asking) onClear()
                        asking = !asking
                    },
                    color = if (asking) Theme.colors.bin else Theme.colors.accent,
                    filled = false,
                )
            }
        }
        if (asking) Text(after, color = Theme.colors.bin)
    }
}

@Composable
private fun UseRow(use: Use) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(use.name, modifier = Modifier.weight(1f))
        Text(formatSize(use.bytes), style = Type.counter, color = Theme.colors.muted)
    }
}
