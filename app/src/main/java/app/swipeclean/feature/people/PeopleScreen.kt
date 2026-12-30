package app.swipeclean.feature.people

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.toIntRect
import app.swipeclean.core.faces.FaceRef
import app.swipeclean.core.faces.ScanState
import app.swipeclean.core.media.Album
import app.swipeclean.core.media.photoCount
import app.swipeclean.core.media.thumbnail
import app.swipeclean.feature.grid.edgeScroll
import app.swipeclean.feature.grid.pinchColumns
import app.swipeclean.feature.grid.selectByDrag
import app.swipeclean.ui.component.ContextMenu
import app.swipeclean.ui.component.IconAction
import app.swipeclean.ui.component.MenuAction
import app.swipeclean.ui.component.Message
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.component.TopBar
import app.swipeclean.ui.component.controlShape
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import coil3.compose.AsyncImage
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.EllipsisVertical
import com.composables.icons.lucide.Eye
import com.composables.icons.lucide.EyeOff
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Merge
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.ScanFace
import com.composables.icons.lucide.Star
import com.composables.icons.lucide.Ungroup
import com.composeunstyled.Text
import com.composeunstyled.UnstyledButton
import com.composeunstyled.UnstyledIcon
import java.io.File
import kotlin.math.roundToInt

private val PEOPLE_COLUMNS = 2..5
private val GHOST = 88.dp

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
                            .background(if (on) Theme.colors.accent else Theme.colors.control),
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

/** Marks a favourite. Tapping it takes them off the favourites. */
@Composable
fun FavouriteStar(onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    val colors = Theme.colors
    UnstyledButton(
        onClick = onClick,
        modifier = modifier.size(size).clip(CircleShape).background(colors.accent),
        indication = LocalIndication.current,
    ) {
        UnstyledIcon(
            Lucide.Star,
            contentDescription = "Remove from favourites",
            modifier = Modifier.size(size * 0.6f),
            tint = colors.onAccent,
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
    onFavourite: (Long, Boolean) -> Unit,
    onChooseAlbums: () -> Unit,
    onNameFaces: () -> Unit,
    modifier: Modifier = Modifier,
    /** Set while the unnamed faces are being sorted again. */
    rescanning: Float? = null,
    rescanResult: String? = null,
    onRescan: () -> Unit = {},
    /** Destroys a group, leaving each face on its own. */
    onBreakUp: (Long) -> Unit = {},
) {
    var columns by rememberSaveable { mutableIntStateOf(3) }
    val count by rememberUpdatedState(columns)
    var othersOpen by rememberSaveable { mutableStateOf(false) }
    var hiddenOpen by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf<Pair<Long, IntOffset>?>(null) }
    var dropped by remember { mutableStateOf<Pair<PersonInfo, PersonInfo>?>(null) }
    // The person held, where the finger is, and whether it has left their tile.
    var held by remember { mutableStateOf<Long?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var moved by remember { mutableStateOf(false) }
    var scrollSpeed by remember { mutableFloatStateOf(0f) }
    val grid = rememberLazyGridState()
    val edge = with(LocalDensity.current) { 96.dp.toPx() }
    val fastest = with(LocalDensity.current) { 16.dp.toPx() }
    val ghostPx = with(LocalDensity.current) { GHOST.toPx() }
    var renaming by remember { mutableStateOf<PersonInfo?>(null) }
    var merging by remember { mutableStateOf<PersonInfo?>(null) }
    val haptics = LocalHapticFeedback.current

    val all = people.orEmpty()
    val (hidden, visible) = all.partition { it.person.hidden }
    val (listed, others) = visible.partition { it.listed }
    // The gesture handlers live as long as the grid, so they read through this.
    val everyone by rememberUpdatedState(all)
    val open by rememberUpdatedState(onOpen)
    val favourite by rememberUpdatedState(onFavourite)

    /** Whose tile is under [point]. Section titles have text for keys, so they are passed over. */
    fun personAt(point: Offset): PersonInfo? {
        // Above or below the grid are tiles scrolled out of sight, which nobody is aiming at.
        if (point.y < 0 || point.y > grid.layoutInfo.viewportSize.height) return null
        val target = point.round() + IntOffset(0, grid.layoutInfo.viewportStartOffset)
        val id = grid.layoutInfo.visibleItemsInfo
            .firstOrNull { it.size.toIntRect().contains(target - it.offset) }?.key
        return everyone.firstOrNull { it.id == id }
    }
    val over = if (held != null && moved) personAt(finger)?.takeIf { it.id != held } else null

    // Holding someone near the top or bottom scrolls, to reach a person further away.
    LaunchedEffect(scrollSpeed) {
        while (scrollSpeed != 0f) {
            withFrameNanos {}
            grid.scrollBy(scrollSpeed)
        }
    }

    @Composable
    fun Tile(person: PersonInfo) {
        Column(
            // Touch is handled by the grid; this is for screen readers.
            Modifier.semantics(mergeDescendants = true) {
                onClick("Open") { onOpen(person); true }
                onLongClick("Person actions") { menu = person.id to IntOffset.Zero; true }
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box {
                AsyncImage(
                    model = person.picture(crop),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(CircleShape).background(Theme.colors.surface)
                        .border(3.dp, if (over?.id == person.id) Theme.colors.accent else Color.Transparent, CircleShape)
                        .alpha(if (held == person.id && moved) 0.35f else 1f),
                )
                // Only favourites carry a star; double tap or hold makes one.
                if (person.person.favourite) {
                    FavouriteStar(
                        { onFavourite(person.id, false) },
                        Modifier.align(Alignment.BottomEnd),
                        size = if (columns > 4) 16.dp else 22.dp,
                    )
                }
            }
            Text(person.label, style = Type.body, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
            Text(photoCount(person.photos.size), style = Type.label, color = Theme.colors.muted, maxLines = 1)
            val added = person.fresh.size
            if (added > 0) Text("$added new", style = Type.label, color = Theme.colors.accent, maxLines = 1)
        }
    }

    Column(modifier.fillMaxSize()) {
        TopBar("People") {
            if (visible.any { it.person.name == null }) TextAction("Name faces", onNameFaces, filled = false)
            TextAction("Albums", onChooseAlbums, filled = false)
            if (rescanning == null && all.any { it.person.name == null }) MoreMenu(onRescan)
        }
        if (scan != null) ScanProgress(scan)
        if (rescanning != null) {
            ProgressRow("Rescanning unnamed faces, ${(rescanning * 100).toInt()}%", rescanning)
        } else if (rescanResult != null) {
            Text(
                rescanResult,
                style = Type.label,
                color = Theme.colors.muted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (people != null && all.isEmpty()) {
            Message(
                if (scan != null) "Looking for faces" else "No faces found",
                if (scan != null) "People show up here as they are found. You can leave the app."
                else "Choose other albums with the button above.",
                Modifier.weight(1f),
            )
        } else {
            Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = grid,
                modifier = Modifier.fillMaxSize()
                    .testTag("people")
                    .pinchColumns { step -> columns = (count + step).coerceIn(PEOPLE_COLUMNS) }
                    .selectByDrag(
                        onTap = { point -> personAt(point)?.let(open) },
                        onDoubleTap = { point ->
                            personAt(point)?.let {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                favourite(it.id, !it.person.favourite)
                            }
                        },
                        onStart = { point ->
                            personAt(point)?.let {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                held = it.id
                                finger = point
                                moved = false
                            }
                        },
                        onDrag = { point ->
                            if (held != null) {
                                finger = point
                                if (personAt(point)?.id != held) moved = true
                                scrollSpeed = edgeScroll(point.y, grid.layoutInfo.viewportSize.height, edge, fastest)
                            }
                        },
                        onEnd = {
                            val from = everyone.firstOrNull { it.id == held }
                            if (from != null) {
                                val into = personAt(finger)?.takeIf { it.id != from.id }
                                // Held and let go where it was: show what can be done.
                                if (!moved) menu = from.id to finger.round()
                                else if (into != null) dropped = from to into
                            }
                            held = null
                            scrollSpeed = 0f
                        },
                        onCancel = {
                            held = null
                            scrollSpeed = 0f
                        },
                    ),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                items(listed, key = { it.id }) { Tile(it) }
                fun section(title: String, list: List<PersonInfo>, open: Boolean, toggle: () -> Unit) {
                    if (list.isEmpty()) return
                    item(key = title, span = { GridItemSpan(maxLineSpan) }) {
                        Box(contentAlignment = Alignment.Center) {
                            TextAction("${if (open) "Hide" else "Show"} $title (${list.size})", toggle, filled = false)
                        }
                    }
                    if (open) items(list, key = { it.id }) { Tile(it) }
                }
                section("others", others, othersOpen) { othersOpen = !othersOpen }
                section("hidden people", hidden, hiddenOpen) { hiddenOpen = !hiddenOpen }
            }
            all.firstOrNull { it.id == held }?.takeIf { moved }?.let { person ->
                AsyncImage(
                    model = person.picture(crop),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        // Above the finger, so the face under it can be seen.
                        .offset { IntOffset((finger.x - ghostPx / 2).roundToInt(), (finger.y - ghostPx).roundToInt()) }
                        .size(GHOST)
                        .clip(CircleShape)
                        .border(2.dp, Theme.colors.accent, CircleShape),
                )
            }
            menu?.let { (id, at) ->
                all.firstOrNull { it.id == id }?.let { person ->
                    ContextMenu(
                        listOf(
                            MenuAction(if (person.person.favourite) "Unfavourite" else "Favourite", Lucide.Star) {
                                onFavourite(person.id, !person.person.favourite)
                            },
                            MenuAction("Rename", Lucide.Pencil) { renaming = person },
                            MenuAction("Merge with…", Lucide.Merge) { merging = person },
                            if (person.person.hidden) MenuAction("Show again", Lucide.Eye) { onHide(person.id, false) }
                            else MenuAction("Hide", Lucide.EyeOff) { onHide(person.id, true) },
                            MenuAction(
                                "Break up group",
                                Lucide.Ungroup,
                                destructive = true,
                                confirm = "Tap again to break up",
                            ) { onBreakUp(person.id) },
                        ),
                        onDismiss = { menu = null },
                        at = at,
                    )
                }
            }
            }
        }
    }

    renaming?.let { person ->
        NameDialog(
            current = person.person.name.orEmpty(),
            others = all.filter { it.id != person.id },
            crop = crop,
            onDismiss = { renaming = null },
            onName = { onRename(person.id, it) },
            onMerge = { onMerge(person.id, it.id) },
        )
    }
    dropped?.let { (from, into) ->
        MergeDialog(from, into, crop, onDismiss = { dropped = null }, onMerge = { onMerge(from.id, into.id) })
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
    ProgressRow(
        when {
            total == null -> "Waiting to look for faces"
            scan.grouping -> "Grouping faces, ${scan.done}%"
            else -> "Looking for faces, ${scan.done} of $total photos"
        },
        if (total == null || total == 0) 0f else scan.done.toFloat() / total,
    )
}

/** What is being done, over a thin bar of how far it has got. */
@Composable
private fun ProgressRow(label: String, done: Float) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text(label, style = Type.label, color = Theme.colors.muted)
        Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp).background(Theme.colors.control)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(done).background(Theme.colors.accent))
        }
    }
}

/** What is used now and then, folded away at the end of the header. */
@Composable
private fun MoreMenu(onRescan: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val below = with(LocalDensity.current) { 48.dp.roundToPx() }
    Box {
        IconAction(Lucide.EllipsisVertical, "More", { open = true })
        if (open) {
            ContextMenu(
                listOf(MenuAction("Rescan unnamed faces", Lucide.ScanFace) { onRescan() }),
                onDismiss = { open = false },
                at = IntOffset(0, below),
            )
        }
    }
}
