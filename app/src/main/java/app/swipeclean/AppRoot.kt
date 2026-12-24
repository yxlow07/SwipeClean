package app.swipeclean

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import app.swipeclean.core.data.Settings
import app.swipeclean.core.media.PhotoAccess
import app.swipeclean.core.media.sorted
import app.swipeclean.feature.albums.AlbumGrid
import app.swipeclean.feature.grid.GridScreen
import app.swipeclean.feature.permission.PermissionScreen
import app.swipeclean.feature.permission.SelectedOnlyNotice
import app.swipeclean.feature.viewer.ViewerScreen
import app.swipeclean.ui.component.Message
import app.swipeclean.ui.component.TopBar
import app.swipeclean.ui.theme.Theme
import kotlinx.serialization.Serializable

@Serializable
data object AlbumsKey : NavKey

@Serializable
data class GridKey(val bucketId: Long) : NavKey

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
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    NavDisplay(
        backStack = backStack,
        onBack = ::back,
        entryProvider = entryProvider {
            entry<AlbumsKey> {
                Column(Modifier.fillMaxSize()) {
                    TopBar("Albums")
                    if (access == PhotoAccess.Selected) SelectedOnlyNotice(model::refreshAccess)
                    if (!library.loading && library.albums.isEmpty()) {
                        Message("No photos yet", "Photos you take or save will show up here as albums.")
                    } else {
                        AlbumGrid(library.albums, onOpen = { backStack.add(GridKey(it.id)) })
                    }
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
