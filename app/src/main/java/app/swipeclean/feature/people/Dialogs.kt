package app.swipeclean.feature.people

import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.swipeclean.core.faces.FaceRef
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.component.controlShape
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import coil3.compose.AsyncImage
import com.composeunstyled.Text
import java.io.File

@Composable
internal fun Panel(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(controlShape).background(Theme.colors.surface).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = Type.title)
            content()
        }
    }
}

/**
 * Names a person. Names already given are suggested as you type; using one someone else has
 * makes the two one person.
 */
@Composable
fun NameDialog(
    current: String,
    others: List<PersonInfo>,
    crop: (FaceRef) -> File,
    onDismiss: () -> Unit,
    onName: (String) -> Unit,
    onMerge: (PersonInfo) -> Unit,
) {
    var value by remember { mutableStateOf(TextFieldValue(current, TextRange(0, current.length))) }
    val name = value.text.trim()
    val same = others.named(name)
    fun done() {
        if (same != null) onMerge(same) else onName(name)
        onDismiss()
    }
    Panel("Name", onDismiss) {
        // Gives way to the buttons when the keyboard leaves little room.
        NameEntry(value, { value = it }, others, crop, ::done, Modifier.weight(1f, fill = false))
        if (same != null) Text("Someone is already called ${same.label}. Saving merges the two.", style = Type.label)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextAction("Cancel", onDismiss, filled = false)
            TextAction(if (same != null) "Merge" else "Save", ::done)
        }
    }
}

/** The person already called [name], whatever the capitals. */
fun List<PersonInfo>.named(name: String): PersonInfo? =
    firstOrNull { name.isNotEmpty() && it.person.name.equals(name, ignoreCase = true) }

/** A field for a name, over a list of the names already given that match what is typed. */
@Composable
fun NameEntry(
    value: TextFieldValue,
    onValue: (TextFieldValue) -> Unit,
    others: List<PersonInfo>,
    crop: (FaceRef) -> File,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val name = value.text.trim()
    val focus = remember { FocusRequester() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicTextField(
            value = value,
            onValueChange = onValue,
            singleLine = true,
            textStyle = Type.body.copy(color = Theme.colors.text),
            cursorBrush = SolidColor(Theme.colors.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .testTag("name")
                .clip(controlShape)
                .background(Theme.colors.background)
                .border(1.dp, Theme.colors.muted.copy(alpha = 0.35f), controlShape)
                .padding(14.dp),
        )
        LaunchedEffect(Unit) { focus.requestFocus() }
        if (others.named(name) == null) {
            // Names starting with what you typed come first.
            val matches = others.filter { it.person.name?.contains(name, ignoreCase = true) == true }
                .sortedByDescending { it.person.name!!.startsWith(name, ignoreCase = true) }
            LazyColumn(Modifier.heightIn(max = 260.dp).testTag("suggestions")) {
                items(matches, key = { it.id }) { person ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable {
                            val full = person.person.name!!
                            onValue(TextFieldValue(full, TextRange(full.length)))
                        },
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            model = person.picture(crop),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.width(40.dp).aspectRatio(1f).clip(CircleShape),
                        )
                        Text(person.label, style = Type.body, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Chooses a person, or a new one when [onNew] is given. */
@Composable
fun PersonPicker(
    title: String,
    people: List<PersonInfo>,
    crop: (FaceRef) -> File,
    onDismiss: () -> Unit,
    onPick: (PersonInfo) -> Unit,
    onNew: (() -> Unit)? = null,
) {
    Panel(title, onDismiss) {
        if (onNew != null) {
            TextAction("New person", { onNew(); onDismiss() }, filled = false)
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.heightIn(max = 420.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(people, key = { it.id }) { person ->
                Face(person, crop, Modifier.clickable { onPick(person); onDismiss() })
            }
        }
    }
}

/** A person's face with their name under it. */
@Composable
private fun Face(person: PersonInfo, crop: (FaceRef) -> File, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        AsyncImage(
            model = person.picture(crop),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(CircleShape),
        )
        Text(person.label, style = Type.label, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Asks before two people dragged together become one, as that is not easily taken apart. */
@Composable
fun MergeDialog(
    from: PersonInfo,
    into: PersonInfo,
    crop: (FaceRef) -> File,
    onDismiss: () -> Unit,
    onMerge: () -> Unit,
) {
    Panel("Merge these two?", onDismiss) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally)) {
            Face(from, crop, Modifier.width(96.dp))
            Face(into, crop, Modifier.width(96.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextAction("Cancel", onDismiss, filled = false)
            TextAction("Merge", { onMerge(); onDismiss() })
        }
    }
}
