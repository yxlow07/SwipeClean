package app.swipeclean.feature.permission

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.swipeclean.core.media.photoPermissions
import app.swipeclean.ui.component.Message
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import com.composeunstyled.Text

@Composable
fun PermissionScreen(onChanged: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var refused by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        refused = results.values.none { it }
        onChanged()
    }
    Message(
        title = "Allow access to your photos",
        body = if (refused) "Access was refused. Turn on Photos for SwipeClean in Android settings."
        else "SwipeClean shows your albums and moves the photos you choose to the bin. Nothing leaves your phone.",
        action = if (refused) "Open settings" else "Allow access",
        onAction = {
            if (refused) {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                )
            } else {
                request.launch(photoPermissions)
            }
        },
        modifier = modifier,
    )
}

/** Android 14 lets the user share only some photos. Say so, and offer to change it. */
@Composable
fun SelectedOnlyNotice(onChanged: () -> Unit) {
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onChanged() }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Showing only the photos you selected", style = Type.label, color = Theme.colors.muted, modifier = Modifier.weight(1f))
        TextAction("Change", { request.launch(photoPermissions) }, filled = false)
    }
}
