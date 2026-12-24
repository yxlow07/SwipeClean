package app.swipeclean

import android.content.Intent
import android.net.Uri
import android.provider.Settings as Settings_
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import app.swipeclean.core.data.Settings
import app.swipeclean.core.media.PhotoAccess
import app.swipeclean.core.media.sorted
import app.swipeclean.feature.albums.AlbumGrid
import app.swipeclean.feature.bin.BinScreen
import app.swipeclean.feature.grid.GridScreen
import app.swipeclean.feature.permission.PermissionScreen
import app.swipeclean.feature.permission.SelectedOnlyNotice
import app.swipeclean.feature.settings.SettingsScreen
import app.swipeclean.feature.viewer.ViewerScreen
import app.swipeclean.ui.component.Choice
import app.swipeclean.ui.component.IconAction
import app.swipeclean.ui.component.Message
import app.swipeclean.ui.component.TopBar
import app.swipeclean.ui.theme.Theme
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Settings
import kotlinx.serialization.Serializable

@Serializable
data object AlbumsKey : NavKey

@Serializable
data class GridKey(val bucketId: Long) : NavKey

@Serializable
data object BinKey : NavKey

@Serializable
data object SettingsKey : NavKey

@Serializable
data class ViewerKey(val bucketId: Long, val photoId: Long) : NavKey

@Composable
fun AppRoot(model: LibraryViewModel, settings: Settings) {
    val access by model.photoAccess.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(Theme.colors.background).safeDrawingPadding()) {
        if (access == PhotoAccess.None) {
            PermissionScreen(onChanged = model::refreshAccess)
        } else {
            Screens(model, settings, access)
        }
    }
}

@Composable
private fun Screens(model: LibraryViewModel, settings: Settings, access: PhotoAccess) {
    val library by model.library.collectAsStateWithLifecycle()
    val backStack = rememberNavBackStack(AlbumsKey)
    fun back() {
        if (backStack.size <= 1) return
        // Leaving an album is the moment to move the swiped photos to the system trash.
        if (backStack.last() is GridKey) model.moveStagedToTrash()
        backStack.removeAt(backStack.lastIndex)
    }
    /** The bottom bar switches between top-level screens, with albums underneath. */
    fun show(key: NavKey) {
        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
        if (key != AlbumsKey) backStack.add(key)
    }

    // Whatever the user answers in Android's dialog, the real state is read back afterwards.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        model.reconcile()
    }
    LaunchedEffect(Unit) {
        model.requests.collect { launcher.launch(IntentSenderRequest.Builder(it.intentSender).build()) }
    }

    NavDisplay(
        backStack = backStack,
        onBack = ::back,
        entryProvider = entryProvider {
            entry<AlbumsKey> {
                Column(Modifier.fillMaxSize()) {
                    TopBar("Albums") {
                        IconAction(Lucide.Settings, "Settings", { backStack.add(SettingsKey) })
                    }
                    if (access == PhotoAccess.Selected) SelectedOnlyNotice(model::refreshAccess)
                    if (!library.loading && library.albums.isEmpty()) {
                        Message("No photos yet", "Photos you take or save will show up here as albums.", Modifier.weight(1f))
                    } else {
                        AlbumGrid(library.albums, onOpen = { backStack.add(GridKey(it.id)) }, Modifier.weight(1f))
                    }
                    BottomBar(AlbumsKey, ::show)
                }
            }
            entry<SettingsKey> {
                val silent by model.canManageMedia.collectAsStateWithLifecycle()
                SettingsScreen(settings, silent, model::wouldExpire, onChange = model::update, onBack = ::back)
            }
            entry<BinKey> {
                val photos by model.bin.collectAsStateWithLifecycle()
                val silent by model.canManageMedia.collectAsStateWithLifecycle()
                val context = LocalContext.current
                Column(Modifier.fillMaxSize()) {
                    BinScreen(
                        photos = photos,
                        canManageMedia = silent,
                        onMove = model::moveStagedToTrash,
                        onRestore = model::restore,
                        onDelete = model::delete,
                        onAllowSilent = {
                            context.startActivity(
                                Intent(Settings_.ACTION_REQUEST_MANAGE_MEDIA, Uri.parse("package:${context.packageName}")),
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                    BottomBar(BinKey, ::show)
                }
            }
            entry<GridKey> { key ->
                val photos = remember(library.items, settings.sort) {
                    library.album(key.bucketId).sorted(settings.sort)
                }
                GridScreen(
                    title = photos.firstOrNull()?.bucketName ?: "Album",
                    photos = photos,
                    sort = settings.sort,
                    scrollTo = model.lastViewedId,
                    onSort = { order -> model.update { it.copy(sort = order) } },
                    onOpen = { backStack.add(ViewerKey(key.bucketId, it.id)) },
                    onBack = ::back,
                )
            }
            entry<ViewerKey> { key ->
                val photos = remember(library.items, settings.sort) {
                    library.album(key.bucketId).sorted(settings.sort)
                }
                val staged by model.staged.collectAsStateWithLifecycle()
                ViewerScreen(
                    photos = photos,
                    startId = key.photoId,
                    stagedCount = staged.size,
                    stagedBytes = staged.sumOf { it.sizeBytes },
                    canUndo = model.canUndo,
                    onBin = model::bin,
                    onUndo = model::undo,
                    onViewed = { model.lastViewedId = it },
                    onClose = ::back,
                )
            }
        },
    )
}

@Composable
private fun BottomBar(current: NavKey, onSelect: (NavKey) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Choice("Albums", current == AlbumsKey) { onSelect(AlbumsKey) }
        Choice("Bin", current == BinKey) { onSelect(BinKey) }
    }
}
