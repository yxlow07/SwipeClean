package app.swipeclean.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.swipeclean.core.faces.FaceRef
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.search.Filter
import app.swipeclean.feature.grid.GridScreen
import app.swipeclean.feature.people.PersonInfo
import app.swipeclean.ui.component.IconAction
import app.swipeclean.ui.component.Message
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.component.controlShape
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import coil3.compose.AsyncImage
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.X
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import java.io.File

private const val SUGGESTED = 20

/** Looks like the field it opens, at the top of Albums. */
@Composable
fun SearchBar(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(controlShape).background(Theme.colors.surface)
            .clickable(onClick = onOpen).heightIn(min = 48.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        UnstyledIcon(Lucide.Search, contentDescription = null, tint = Theme.colors.muted)
        Text("Search photos", color = Theme.colors.muted)
    }
}

/** People whose name starts with the last word typed; otherwise everyone listed, named first. */
fun suggested(people: List<PersonInfo>, chosen: Set<Long>, typed: String): List<PersonInfo> {
    val open = people.filter { it.listed && !it.person.hidden && it.id !in chosen }
        .sortedBy { it.person.name == null }
    val last = typed.takeLastWhile { it != ' ' }
    val named = open.filter { last.isNotEmpty() && it.person.name?.startsWith(last, ignoreCase = true) == true }
    return named.ifEmpty { open }.take(SUGGESTED)
}

@Composable
fun SearchScreen(
    search: SearchViewModel,
    results: Results,
    people: List<PersonInfo>,
    crop: (FaceRef) -> File,
    /** How many photos picture search can find so far. */
    indexed: Int,
    columns: Int,
    scrollTo: Long?,
    canUndo: Boolean,
    onColumns: (Int) -> Unit,
    onOpen: (MediaItem) -> Unit,
    onBin: (List<MediaItem>) -> Unit,
    onUndo: () -> Unit,
    onLike: (List<MediaItem>) -> Unit,
    onTag: (List<MediaItem>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GridScreen(
        title = "Search",
        photos = results.photos,
        sort = null,
        columns = columns,
        scrollTo = scrollTo,
        canUndo = canUndo,
        onColumns = onColumns,
        onSort = {},
        onOpen = onOpen,
        onBin = onBin,
        onUndo = onUndo,
        onFindSimilar = null,
        onLike = onLike,
        onTag = onTag,
        status = null,
        onBack = onBack,
        toTopOn = results.asked,
        header = {
            Header(search, results, people, crop, canUndo, onUndo, onBack)
        },
        empty = {
            val asked = results.asked.isNotEmpty()
            Message(
                if (asked) "Nothing found" else "Find a photo",
                when {
                    indexed == 0 -> "To search what is in your photos, index them in Settings. People, dates and albums already work."
                    asked -> "Try other words, or remove one of the filters."
                    else -> "Describe what is in it, or text written on it. Add a date, an album or a person."
                },
            )
        },
        modifier = modifier,
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Header(
    search: SearchViewModel,
    results: Results,
    people: List<PersonInfo>,
    crop: (FaceRef) -> File,
    canUndo: Boolean,
    onUndo: () -> Unit,
    onBack: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalFocusManager.current
    // Coming back from a photo must not bring the keyboard up again.
    LaunchedEffect(Unit) { if (search.field.text.isEmpty() && search.chosen.isEmpty()) focus.requestFocus() }
    Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Lucide.ArrowLeft, "Back", onBack)
            Row(
                Modifier.weight(1f).clip(controlShape).background(Theme.colors.surface).heightIn(min = 48.dp).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = search.field,
                    onValueChange = { search.field = it },
                    modifier = Modifier.weight(1f).focusRequester(focus).testTag("search")
                        .semantics { contentDescription = "Search" },
                    textStyle = Type.body.copy(color = Theme.colors.text),
                    cursorBrush = SolidColor(Theme.colors.accent),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard.clearFocus() }),
                    decorationBox = { field ->
                        if (search.field.text.isEmpty()) Text("Search photos", color = Theme.colors.muted)
                        field()
                    },
                )
                if (search.field.text.isNotEmpty()) IconAction(Lucide.X, "Clear", { search.field = TextFieldValue() })
            }
            if (canUndo) TextAction("Undo", onUndo, filled = false)
        }

        val chosen = people.filter { it.id in search.chosen }
        if (chosen.isNotEmpty() || results.query.filters.isNotEmpty()) {
            FlowRow(
                Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                chosen.forEach { person ->
                    Chip(person.label, person.picture(crop)) { search.chosen -= person.id }
                }
                results.query.filters.forEach { filter ->
                    val label = if (filter is Filter.InAlbum) "Album: ${filter.label}" else filter.label
                    // Removing it searches for the words themselves.
                    Chip(label, null) { search.ignored += filter.label.lowercase() }
                }
            }
        }

        val row = suggested(people, search.chosen, search.field.text)
        if (row.isNotEmpty()) {
            LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(row, key = { it.id }) { person ->
                    Column(
                        Modifier.width(56.dp).clickable {
                            search.chosen += person.id
                            // A half-typed name has done its job.
                            val text = search.field.text
                            val last = text.takeLastWhile { it != ' ' }
                            if (last.isNotEmpty() && person.person.name?.startsWith(last, ignoreCase = true) == true) {
                                val rest = text.dropLast(last.length)
                                search.field = TextFieldValue(rest, TextRange(rest.length))
                            }
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AsyncImage(
                            model = person.picture(crop),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(56.dp).clip(CircleShape),
                        )
                        Text(person.label, style = Type.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun Chip(label: String, picture: Any?, onRemove: () -> Unit) {
    Row(
        Modifier.clip(controlShape).background(Theme.colors.surface).clickable(onClickLabel = "Remove", onClick = onRemove)
            .heightIn(min = 36.dp).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (picture != null) {
            AsyncImage(picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(24.dp).clip(CircleShape))
        }
        Text(label, style = Type.label, maxLines = 1)
        UnstyledIcon(Lucide.X, contentDescription = "Remove", tint = Theme.colors.muted, modifier = Modifier.size(14.dp))
    }
}
