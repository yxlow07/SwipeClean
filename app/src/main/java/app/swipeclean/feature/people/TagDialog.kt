package app.swipeclean.feature.people

import app.swipeclean.ui.component.Panel
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.swipeclean.core.faces.FaceRef
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.component.controlShape
import app.swipeclean.ui.theme.Theme
import app.swipeclean.ui.theme.Type
import coil3.compose.AsyncImage
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Lucide
import com.composeunstyled.Text
import com.composeunstyled.UnstyledIcon
import java.io.File

/**
 * Says who is in one or several photos. Each tap takes effect at once. Someone is ticked
 * when they are in all of them.
 */
@Composable
fun TagDialog(
    photos: Set<Long>,
    people: List<PersonInfo>,
    crop: (FaceRef) -> File,
    onTag: (person: Long) -> Unit,
    onUntag: (person: Long) -> Unit,
    onNewName: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var typed by remember { mutableStateOf("") }
    val name = typed.trim()
    fun has(person: PersonInfo) = person.photos.mapTo(HashSet()) { it.id }.containsAll(photos)
    val offered = people.filter { it.listed && !it.person.hidden }
    // Those already in the photo come first, and tiles don't jump about as you tick them.
    val first = remember(offered.isEmpty()) { offered.filter(::has).mapTo(HashSet()) { it.id } }
    val shown = offered
        .filter { name.isEmpty() || it.label.contains(name, ignoreCase = true) }
        .sortedByDescending { it.id in first }
    val exact = people.named(name)

    fun add() {
        if (name.isEmpty()) return
        if (exact != null) onTag(exact.id) else onNewName(name)
        typed = ""
    }

    Panel(if (photos.size == 1) "Who is in this photo?" else "Who is in these ${photos.size} photos?", onDismiss) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = typed,
                onValueChange = { typed = it },
                singleLine = true,
                textStyle = Type.body.copy(color = Theme.colors.text),
                cursorBrush = SolidColor(Theme.colors.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                modifier = Modifier
                    .weight(1f)
                    .testTag("tag name")
                    .clip(controlShape)
                    .background(Theme.colors.background)
                    .border(1.dp, Theme.colors.muted.copy(alpha = 0.35f), controlShape)
                    .padding(14.dp),
                decorationBox = { field ->
                    if (typed.isEmpty()) Text("Find or add a name", color = Theme.colors.muted)
                    field()
                },
            )
            if (name.isNotEmpty()) TextAction("Add", ::add)
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.weight(1f, fill = false).heightIn(max = 360.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(shown, key = { it.id }) { person ->
                val on = has(person)
                Column(
                    Modifier.toggleable(on, role = Role.Checkbox) { if (it) onTag(person.id) else onUntag(person.id) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box {
                        AsyncImage(
                            model = person.picture(crop),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(CircleShape)
                                .border(3.dp, if (on) Theme.colors.accent else Color.Transparent, CircleShape),
                        )
                        if (on) {
                            UnstyledIcon(
                                Lucide.Check,
                                contentDescription = null,
                                modifier = Modifier.align(Alignment.BottomEnd).clip(CircleShape)
                                    .background(Theme.colors.accent).padding(3.dp).size(16.dp),
                                tint = Theme.colors.onAccent,
                            )
                        }
                    }
                    Text(person.label, style = Type.label, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextAction("Done", onDismiss)
        }
    }
}
