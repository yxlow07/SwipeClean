package app.swipeclean.feature.people

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.swipeclean.core.faces.FaceRef
import app.swipeclean.core.faces.ScanState
import app.swipeclean.core.media.Album
import app.swipeclean.core.media.photoCount
import app.swipeclean.core.media.thumbnail
import app.swipeclean.feature.grid.pinchColumns
import app.swipeclean.ui.component.ContextMenu
import app.swipeclean.ui.component.MenuAction
import app.swipeclean.ui.component.Message
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.component.TopBar
import app.swipeclean.ui.component.controlShape
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import coil3.compose.AsyncImage
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Eye
import com.composables.icons.lucide.EyeOff
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Merge
import com.composables.icons.lucide.Pencil
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import java.io.File

private val PEOPLE_COLUMNS = 2..5

/** Chooses which albums to look for faces in. */
@Composable
fun AlbumPicker(
    albums: List<Album>,
    chosen: Set<Long>,
    onScan: (Set<Long>) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    // Before the first choice, the camera's albums are ticked.
    var picked by remember(albums.isEmpty()) {
        mutableStateOf(chosen.ifEmpty { albums.filter { it.name.equals("Camera", ignoreCase = true) }.map { it.id }.toSet() })
    }
    Column(modifier.fillMaxSize()) {
        TopBar("People", subtitle = "Which albums should be searched for faces?", onBack = onBack)
        LazyColumn(Modifier.weight(1f)) {
            items(albums, key = { it.id }) { album ->
                val on = album.id in picked
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(on, role = Role.Checkbox) { picked = if (it) picked + album.id else picked - album.id }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AsyncImage(
                        model = album.cover.thumbnail,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(52.dp).clip(controlShape),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(album.name, style = Type.body, maxLines = 1)
                        Text(photoCount(album.count), style = Type.label, color = Theme.colors.muted)
                    }
                    Box(
                        Modifier.size(24.dp).clip(CircleShape)
                            .background(if (on) Theme.colors.accent else Theme.colors.surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (on) UnstyledIcon(Lucide.Check, null, Modifier.size(16.dp), tint = Theme.colors.onAccent)
                    }
                }
            }
        }
        val count = albums.filter { it.id in picked }.sumOf { it.count }
        TextAction(
            if (count == 0) "Choose an album" else "Look through ${photoCount(count)}",
            onClick = { if (count > 0) onScan(picked) },
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(12.dp),
        )
    }
}

@Composable
fun PeopleScreen(
    people: List<PersonInfo>?,
    scan: ScanState?,
    crop: (FaceRef) -> File,
    onOpen: (PersonInfo) -> Unit,
    onRename: (Long, String) -> Unit,
    onMerge: (from: Long, into: Long) -> Unit,
    onHide: (Long, Boolean) -> Unit,
    onChooseAlbums: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var columns by rememberSaveable { mutableIntStateOf(3) }
    val count by rememberUpdatedState(columns)
    var othersOpen by rememberSaveable { mutableStateOf(false) }
    var hiddenOpen by rememberSaveable { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Long?>(null) }
    var renaming by remember { mutableStateOf<PersonInfo?>(null) }
    var merging by remember { mutableStateOf<PersonInfo?>(null) }
    val haptics = LocalHapticFeedback.current

    val all = people.orEmpty()
    val (hidden, visible) = all.partition { it.person.hidden }
    val (listed, others) = visible.partition { it.listed }

    @Composable
    fun Tile(person: PersonInfo) {
        Column(
            Modifier.combinedClickable(
                onLongClickLabel = "Person actions",
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    menuFor = person.id
                },
                onClick = { onOpen(person) },
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AsyncImage(
                model = crop(person.cover),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(CircleShape).background(Theme.colors.surface),
            )
            Text(person.label, style = Type.body, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
            Text(photoCount(person.photos.size), style = Type.label, color = Theme.colors.muted, maxLines = 1)
            if (menuFor == person.id) {
                ContextMenu(
                    listOf(
                        MenuAction("Rename", Lucide.Pencil) { renaming = person },
                        MenuAction("Merge with…", Lucide.Merge) { merging = person },
                        if (person.person.hidden) MenuAction("Show again", Lucide.Eye) { onHide(person.id, false) }
                        else MenuAction("Hide", Lucide.EyeOff) { onHide(person.id, true) },
                    ),
                    onDismiss = { menuFor = null },
                )
            }
        }
    }

    Column(modifier.fillMaxSize()) {
        TopBar("People") { TextAction("Albums", onChooseAlbums, filled = false) }
        if (scan != null) ScanProgress(scan)
        if (people != null && all.isEmpty()) {
            Message(
                if (scan != null) "Looking for faces" else "No faces found",
                if (scan != null) "People show up here as they are found. You can leave the app."
                else "Choose other albums with the button above.",
                Modifier.weight(1f),
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.weight(1f).fillMaxWidth()
                    .pinchColumns { step -> columns = (count + step).coerceIn(PEOPLE_COLUMNS) },
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                items(listed, key = { it.id }) { Tile(it) }
                fun section(title: String, list: List<PersonInfo>, open: Boolean, toggle: () -> Unit) {
                    if (list.isEmpty()) return
                    item(key = title, span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            "${if (open) "Hide" else "Show"} $title (${list.size})",
                            style = Type.label,
                            color = Theme.colors.accent,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().clickable(onClick = toggle).heightIn(min = 48.dp).padding(14.dp),
                        )
                    }
                    if (open) items(list, key = { it.id }) { Tile(it) }
                }
                section("others", others, othersOpen) { othersOpen = !othersOpen }
                section("hidden people", hidden, hiddenOpen) { hiddenOpen = !hiddenOpen }
            }
        }
    }

    renaming?.let { person ->
        NameDialog(
            current = person.person.name.orEmpty(),
            others = all.filter { it.id != person.id },
            onDismiss = { renaming = null },
            onName = { onRename(person.id, it) },
            onMerge = { onMerge(person.id, it.id) },
        )
    }
    merging?.let { person ->
        PersonPicker(
            "Merge ${person.label} with",
            listed.filter { it.id != person.id },
            crop,
            onDismiss = { merging = null },
            onPick = { onMerge(person.id, it.id) },
        )
    }
}

@Composable
private fun ScanProgress(scan: ScanState) {
    val total = scan.total
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text(
            if (total == null) "Waiting to look for faces" else "Looking for faces, ${scan.done} of $total photos",
            style = Type.label,
            color = Theme.colors.muted,
        )
        Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp).background(Theme.colors.surface)) {
            val done = if (total == null || total == 0) 0f else scan.done.toFloat() / total
            Box(Modifier.fillMaxHeight().fillMaxWidth(done).background(Theme.colors.accent))
        }
    }
}
