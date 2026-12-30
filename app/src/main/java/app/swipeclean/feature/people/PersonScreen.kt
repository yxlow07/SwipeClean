package app.swipeclean.feature.people

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.swipeclean.core.faces.FaceRef
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.PersonSort
import app.swipeclean.core.media.photoCount
import app.swipeclean.feature.grid.SelectableGrid
import app.swipeclean.ui.component.BinButton
import app.swipeclean.ui.component.Choice
import app.swipeclean.ui.component.ContextMenu
import app.swipeclean.ui.component.MenuAction
import app.swipeclean.ui.component.PhotoTile
import app.swipeclean.ui.component.SelectionMark
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.component.TopBar
import app.swipeclean.ui.component.share
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import coil3.compose.AsyncImage
import com.composables.icons.lucide.CircleUser
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Maximize2
import com.composables.icons.lucide.Share2
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.UserMinus
import com.composables.icons.lucide.UserPlus
import com.composables.icons.lucide.Users
import com.composeunstyled.Text
import com.composeunstyled.UnstyledButton
import com.composeunstyled.UnstyledIcon
import java.io.File

/** A tile shows a whole photo, or one face from it. */
private class Entry(val key: Long, val photo: MediaItem, val face: FaceRef?)

@Composable
fun PersonScreen(
    person: PersonInfo,
    /** Everyone else, for moving faces and merging. */
    others: List<PersonInfo>,
    crop: (FaceRef) -> File,
    canUndo: Boolean,
    finding: Boolean,
    onFind: () -> Unit,
    onFavourite: (Boolean) -> Unit,
    columns: Int,
    onColumns: (Int) -> Unit,
    onOpen: (MediaItem) -> Unit,
    onRename: (String) -> Unit,
    onMerge: (from: Long, into: Long) -> Unit,
    /** Null means a new person. */
    onMove: (faces: List<Long>, to: Long?) -> Unit,
    onRemove: (faces: List<Long>) -> Unit,
    onCover: (face: Long) -> Unit,
    /** Takes this person out of whole photos, tags and faces alike. */
    onUntag: (photos: List<Long>) -> Unit,
    onTag: (List<MediaItem>) -> Unit,
    /** Moves tags that have no face to go with them. */
    onMoveTags: (photos: List<Long>, to: Long) -> Unit,
    onBin: (List<MediaItem>) -> Unit,
    onUndo: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    faces: Boolean = false,
    onFaces: (Boolean) -> Unit = {},
    /** [person]'s photos in the order of [sort]. */
    photos: List<MediaItem> = person.photos,
    sort: PersonSort = PersonSort.Newest,
    onSort: (PersonSort) -> Unit = {},
) {
    // Someone only tagged has no faces to show, whatever view was last chosen.
    val faceMode = faces && person.faces.isNotEmpty()
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    // While on, every tile carries a button that takes this person out of it.
    var removing by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf<IntOffset?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var merging by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<List<Long>?>(null) }
    val context = LocalContext.current

    val entries = remember(person, photos, sort, faceMode) {
        if (faceMode) {
            val places = photos.withIndex().associate { it.value.id to it.index }
            val byId = photos.associateBy { it.id }
            val all = person.faces.mapNotNull { face -> byId[face.mediaId]?.let { Entry(face.id, it, face) } }
            // Each face has its own time of being added.
            if (sort == PersonSort.Added) all.sortedByDescending { it.face!!.addedAt }
            else all.sortedBy { places[it.photo.id] }
        } else {
            photos.map { Entry(it.id, it, null) }
        }
    }
    val fresh = remember(person) { person.fresh }
    val heading: (Entry) -> String? = remember(person, sort) {
        { entry -> stretch(sort, entry.photo.takenAt, entry.face?.addedAt ?: person.added[entry.photo.id] ?: 0L) }
    }
    val grid = rememberLazyGridState()
    var shownSort by rememberSaveable { mutableStateOf(sort) }
    LaunchedEffect(sort) {
        if (sort != shownSort) grid.scrollToItem(0)
        shownSort = sort
    }
    // Something selected may have just been moved away.
    val chosen = entries.filter { it.key in selected }
    val selecting = chosen.isNotEmpty()
    BackHandler(removing) { removing = false }
    BackHandler(selecting) { selected = emptySet() }

    fun facesOf(list: List<Entry>): List<Long> {
        val photos = list.mapTo(HashSet()) { it.photo.id }
        return if (faceMode) list.map { it.key } else person.faces.filter { it.mediaId in photos }.map { it.id }
    }
    // Photos where they are only tagged have no face to move or take away.
    fun tagOnly(list: List<Entry>): List<Long> {
        val withFace = person.faces.mapTo(HashSet()) { it.mediaId }
        return list.map { it.photo.id }.filter { it !in withFace }
    }
    fun notThem(list: List<Entry>) {
        if (faceMode) onRemove(facesOf(list)) else onUntag(list.map { it.photo.id })
    }
    var movingTags by remember { mutableStateOf(emptyList<Long>()) }
    fun move(list: List<Entry>) {
        movingTags = tagOnly(list)
        moving = facesOf(list)
    }
    fun act(run: (List<Entry>) -> Unit) = {
        run(chosen)
        selected = emptySet()
    }
    val bin = act { list -> onBin(list.map { it.photo }.distinctBy { it.id }) }

    Column(modifier.fillMaxSize()) {
        if (selecting) {
            TopBar("${chosen.size} selected", onBack = { selected = emptySet() })
        } else {
            TopBar(person.label, subtitle = photoCount(person.photos.size), onBack = onBack) {
                if (canUndo) TextAction("Undo", onUndo, filled = false)
                TextAction("Rename", { renaming = true }, filled = false)
                TextAction("Merge", { merging = true }, filled = false)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Choice("Photos", !faceMode) {
                onFaces(false)
                selected = emptySet()
            }
            if (person.faces.isNotEmpty()) {
                Choice("Faces", faceMode) {
                    onFaces(true)
                    selected = emptySet()
                }
            }
            Choice("Quick remove", removing, icon = Lucide.UserMinus) {
                removing = !removing
                selected = emptySet()
            }
            // Photos they are only tagged in show whole until their face is found there.
            if (finding) {
                TextAction("Looking…", {}, filled = false)
            } else if (tagOnly(entries).isNotEmpty()) {
                TextAction("Find face", onFind, filled = false)
            }
            // Here and not in the top bar, which the name needs.
            Spacer(Modifier.weight(1f))
            if (person.person.favourite) FavouriteStar({ onFavourite(false) })
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PersonSort.entries.forEach { order ->
                Choice(order.label, order == sort) {
                    onSort(order)
                    selected = emptySet()
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            SelectableGrid(
                items = entries,
                key = { it.key },
                state = grid,
                heading = heading,
                columns = columns,
                onColumns = onColumns,
                selected = selected,
                onSelected = { selected = it },
                onOpen = { onOpen(it.photo) },
                onHold = { at, _ -> menu = at },
            ) { entry, isSelected, tileModifier ->
                Box(tileModifier) {
                    if (entry.face == null) {
                        // The whole photo: cropped to a square, whoever stands at the side would be lost.
                        PhotoTile(entry.photo, onClick = null, selected = isSelected, scale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    } else {
                        FaceTile(crop(entry.face), isSelected, Modifier.fillMaxSize())
                    }
                    if (entry.face?.fresh ?: (entry.photo.id in fresh)) NewMark(Modifier.align(Alignment.TopStart))
                    // While selecting, a tap picks.
                    if (removing && !selecting) {
                        RemoveButton(person.label, Modifier.align(Alignment.BottomStart)) { notThem(listOf(entry)) }
                    }
                }
            }
            menu?.takeIf { selecting }?.let { at ->
                ContextMenu(
                    buildList {
                        val one = chosen.singleOrNull()
                        if (one != null) add(MenuAction("Open", Lucide.Maximize2) { onOpen(one.photo) })
                        add(MenuAction("Move to…", Lucide.Users) { move(chosen) })
                        add(MenuAction("Not this person", Lucide.UserMinus, onClick = act(::notThem)))
                        add(MenuAction("Tag people", Lucide.UserPlus, onClick = act { list ->
                            onTag(list.map { it.photo }.distinctBy { it.id })
                        }))
                        if (one != null && facesOf(listOf(one)).isNotEmpty()) {
                            add(MenuAction("Use as cover", Lucide.CircleUser, onClick = act { onCover(facesOf(it).first()) }))
                        }
                        add(MenuAction("Share", Lucide.Share2, onClick = act { list ->
                            context.share(list.map { it.photo }.distinctBy { it.id })
                        }))
                        add(MenuAction("Move to bin", Lucide.Trash2, destructive = true, onClick = bin))
                    },
                    onDismiss = { menu = null },
                    at = at,
                    modal = false,
                )
            }
        }
        if (selecting) {
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                TextAction("Move to…", { move(chosen) }, filled = false)
                TextAction("Not them", act(::notThem), filled = false)
            }
            // The bin takes the whole photo, not only this face.
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) { BinButton(bin) }
        }
    }

    if (renaming) {
        NameDialog(
            current = person.person.name.orEmpty(),
            others = others,
            crop = crop,
            onDismiss = { renaming = false },
            onName = onRename,
            onMerge = { onMerge(person.id, it.id) },
        )
    }
    if (merging) {
        PersonPicker(
            "Merge ${person.label} with",
            others.filter { it.listed },
            crop,
            onDismiss = { merging = false },
            onPick = { onMerge(person.id, it.id) },
        )
    }
    moving?.let { faces ->
        PersonPicker(
            "Move to",
            others.filter { it.listed },
            crop,
            onDismiss = {
                moving = null
                selected = emptySet()
            },
            onPick = {
                if (faces.isNotEmpty()) onMove(faces, it.id)
                if (movingTags.isNotEmpty()) onMoveTags(movingTags, it.id)
            },
            // A new person needs a face to be known by.
            onNew = if (movingTags.isEmpty()) ({ onMove(faces, null) }) else null,
        )
    }
}

@Composable
private fun FaceTile(crop: File, selected: Boolean, modifier: Modifier) {
    Box(
        modifier
            .background(Theme.colors.surface)
            .semantics { this.selected = selected },
    ) {
        AsyncImage(crop, "Face", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (selected) SelectionMark()
    }
}

/** Marks what has joined them since you last looked. */
@Composable
private fun NewMark(modifier: Modifier) {
    Text(
        "New",
        style = Type.label.copy(fontSize = 11.sp),
        color = Theme.colors.onAccent,
        modifier = modifier.padding(4.dp).clip(CircleShape).background(Theme.colors.accent)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** One tap takes this person out of the photo; the bar that follows undoes it. */
@Composable
private fun RemoveButton(name: String, modifier: Modifier, onClick: () -> Unit) {
    UnstyledButton(
        onClick = onClick,
        modifier = modifier.padding(4.dp).size(32.dp).clip(CircleShape)
            .background(Theme.colors.background.copy(alpha = 0.85f)),
        indication = LocalIndication.current,
    ) {
        UnstyledIcon(
            Lucide.UserMinus,
            contentDescription = "Remove $name from this photo",
            modifier = Modifier.size(18.dp),
            tint = Theme.colors.text,
        )
    }
}
