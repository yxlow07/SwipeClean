package app.swipeclean.feature.settings

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.Settings as SystemSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.swipeclean.core.data.Accent
import app.swipeclean.core.data.FACE_MATCHES
import app.swipeclean.core.data.FACE_SIZES
import app.swipeclean.core.data.Settings
import app.swipeclean.core.data.StorageUse
import app.swipeclean.core.data.ThemeMode
import app.swipeclean.core.data.Use
import app.swipeclean.core.data.retentionChoices
import app.swipeclean.core.data.storageUse
import app.swipeclean.core.media.formatSize
import app.swipeclean.core.media.photoCount
import app.swipeclean.ui.component.Choice
import app.swipeclean.ui.component.Slider
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.component.TopBar
import app.swipeclean.ui.component.controlShape
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import com.composeunstyled.Text
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    settings: Settings,
    canManageMedia: Boolean,
    /** How many binned photos would already be expired with a timer of this many days. */
    wouldExpire: (Int) -> Int,
    onChange: ((Settings) -> Settings) -> Unit,
    onResetPeople: () -> Unit,
    modifier: Modifier = Modifier,
    search: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    var pending by remember { mutableStateOf<Int?>(null) }

    Column(modifier.fillMaxSize()) {
        TopBar("Settings")
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Section("Theme") {
                ThemeMode.entries.forEach { mode ->
                    Choice(mode.label, settings.theme == mode) { onChange { it.copy(theme = mode) } }
                }
            }
            // Wallpaper colours bring their own accent.
            if (settings.theme != ThemeMode.Wallpaper) {
                Section("Accent") {
                    Accent.entries.forEach { accent ->
                        Choice(accent.label, settings.accent == accent) { onChange { it.copy(accent = accent) } }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Section("Delete binned photos after") {
                    retentionChoices(debuggable).forEach { days ->
                        Choice(retentionLabel(days), settings.retentionDays == days) {
                            if (wouldExpire(days) > 0) pending = days
                            else {
                                pending = null
                                onChange { it.copy(retentionDays = days) }
                            }
                        }
                    }
                }
                pending?.let { days ->
                    Text(
                        "${photoCount(wouldExpire(days))} already in the bin would be deleted right away.",
                        color = Theme.colors.bin,
                    )
                    TextAction(
                        "Use ${retentionLabel(days)} and delete them",
                        {
                            pending = null
                            onChange { it.copy(retentionDays = days) }
                        },
                        color = Theme.colors.bin,
                    )
                }
            }
            search()
            FaceSize(settings.minFaceSize) { size -> onChange { it.copy(minFaceSize = size) } }
            FaceMatch(settings.faceMatch) { match -> onChange { it.copy(faceMatch = match) } }
            ResetPeople(onResetPeople)
            Storage()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Confirmation dialogs", style = Type.title)
                Text(
                    if (canManageMedia) "Off. SwipeClean can move and delete photos without Android asking each time, and clears expired ones in the background."
                    else "On. Android asks before photos are moved or deleted. Allow media management to skip this.",
                    color = Theme.colors.muted,
                )
                TextAction(
                    "Change in Android settings",
                    {
                        context.startActivity(
                            Intent(SystemSettings.ACTION_REQUEST_MANAGE_MEDIA, Uri.parse("package:${context.packageName}")),
                        )
                    },
                    filled = false,
                )
            }
        }
    }
}

private fun retentionLabel(days: Int): String = if (days == 0) "1 minute" else "$days days"

@Composable
private fun Section(title: String, choices: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = Type.title)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            choices()
        }
    }
}

@Composable
private fun SliderTitle(title: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, style = Type.title)
        Text(value, style = Type.title, color = Theme.colors.accent)
    }
}

/** The smallest face People shows, drawn at its true size within a photo. */
@Composable
private fun FaceSize(value: Float, onChange: (Float) -> Unit) {
    val span = FACE_SIZES.endInclusive - FACE_SIZES.start
    // What the finger is on; saved when it lifts.
    var dragged by remember(value) { mutableStateOf(value) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SliderTitle("Smallest face in People", "${(dragged * 1000).roundToInt() / 10f}%")
        BoxWithConstraints(
            Modifier.fillMaxWidth().aspectRatio(4f / 3).clip(controlShape).background(Theme.colors.surface),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(maxWidth * dragged).clip(CircleShape).background(Theme.colors.accent))
        }
        Text(
            "Faces narrower than this share of a photo’s longer side are ignored.",
            color = Theme.colors.muted,
        )
        Slider(
            fraction = (dragged - FACE_SIZES.start) / span,
            description = "Smallest face",
            onChange = { dragged = FACE_SIZES.start + it * span },
            onDone = { onChange(dragged) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        )
    }
}

/** Right is looser, which is a lower likeness. */
@Composable
private fun FaceMatch(value: Float, onChange: (Float) -> Unit) {
    val span = FACE_MATCHES.endInclusive - FACE_MATCHES.start
    var dragged by remember(value) { mutableStateOf(value) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SliderTitle("Grouping faces", "${(dragged * 100).roundToInt()}% alike")
        Text(
            "How alike faces must be to count as one person; higher is stricter. " +
                "Your names and corrections stay, and people you named gain no faces from a change here.",
            color = Theme.colors.muted,
        )
        Slider(
            fraction = (FACE_MATCHES.endInclusive - dragged) / span,
            description = "Grouping faces",
            onChange = { dragged = FACE_MATCHES.endInclusive - it * span },
            // Whole steps, so that the same place is the same value.
            onDone = { onChange((dragged * 100).roundToInt() / 100f) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Stricter", color = Theme.colors.muted)
            Text("Looser", color = Theme.colors.muted)
        }
    }
}

/** Where the app's data goes. Measured each time Settings is opened. */
@Composable
private fun Storage() {
    val context = LocalContext.current
    val use by produceState<StorageUse?>(null) { value = withContext(Dispatchers.IO) { storageUse(context) } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Storage", style = Type.title)
        val measured = use
        if (measured == null) {
            Text("Measuring…", color = Theme.colors.muted)
        } else {
            measured.kinds.forEach { UseRow(it) }
            Text("Largest files", style = Type.label, color = Theme.colors.muted, modifier = Modifier.padding(top = 8.dp))
            measured.largest.forEach { UseRow(it) }
        }
    }
}

@Composable
private fun UseRow(use: Use) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(use.name, modifier = Modifier.weight(1f))
        Text(formatSize(use.bytes), style = Type.counter, color = Theme.colors.muted)
    }
}

/** Asks twice, as names and corrections cannot be brought back. */
@Composable
private fun ResetPeople(onReset: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Start People over", style = Type.title)
        Text(
            when {
                done -> "Cleared. Open People to choose albums and scan again."
                asking -> "Every group, name, tag and correction will be erased. Your photos stay."
                else -> "Forget the faces found so far and scan again."
            },
            color = if (asking) Theme.colors.bin else Theme.colors.muted,
        )
        if (!done) {
            TextAction(
                if (asking) "Yes, erase them" else "Start over",
                {
                    if (asking) {
                        onReset()
                        done = true
                        asking = false
                    } else {
                        asking = true
                    }
                },
                color = if (asking) Theme.colors.bin else Theme.colors.accent,
                filled = false,
            )
        }
    }
}
