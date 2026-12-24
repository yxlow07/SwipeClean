package app.swipeclean.feature.settings

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.Settings as SystemSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.swipeclean.core.data.Accent
import app.swipeclean.core.data.Settings
import app.swipeclean.core.data.ThemeMode
import app.swipeclean.core.data.retentionChoices
import app.swipeclean.ui.component.Choice
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.component.TopBar
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import com.composeunstyled.Text

@Composable
fun SettingsScreen(
    settings: Settings,
    canManageMedia: Boolean,
    onChange: ((Settings) -> Settings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    Column(modifier.fillMaxSize()) {
        TopBar("Settings", onBack = onBack)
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
            Section("Delete binned photos after") {
                (if (debuggable) listOf(0) + retentionChoices else retentionChoices).forEach { days ->
                    Choice(if (days == 0) "1 minute" else "$days days", settings.retentionDays == days) {
                        onChange { it.copy(retentionDays = days) }
                    }
                }
            }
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

@Composable
private fun Section(title: String, choices: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = Type.title)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            choices()
        }
    }
}
