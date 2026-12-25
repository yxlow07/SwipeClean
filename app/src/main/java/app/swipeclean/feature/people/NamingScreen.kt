package app.swipeclean.feature.people

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.swipeclean.core.faces.FaceRef
import app.swipeclean.core.media.photoCount
import app.swipeclean.ui.component.Message
import app.swipeclean.ui.component.TextAction
import app.swipeclean.ui.component.TopBar
import app.swipeclean.ui.theme.Theme
import com.composeunstyled.Text
import coil3.compose.AsyncImage
import java.io.File

/** How many more faces of the person are shown beside the main one, to tell who it is. */
private const val MORE_FACES = 3

/** Goes through the people without a name, one at a time, those with most photos first. */
@Composable
fun NamingScreen(
    people: List<PersonInfo>,
    crop: (FaceRef) -> File,
    onRename: (Long, String) -> Unit,
    onMerge: (from: Long, into: Long) -> Unit,
    onHide: (Long) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var skipped by rememberSaveable { mutableStateOf(longArrayOf()) }
    val unnamed = people.filter { it.listed && !it.person.hidden && it.person.name == null }
    val waiting = unnamed.filter { it.id !in skipped }
    val person = waiting.firstOrNull()

    Column(modifier.fillMaxSize()) {
        TopBar(
            "Name faces",
            subtitle = if (waiting.isEmpty()) null else "${waiting.size} without a name",
            onBack = onBack,
        )
        if (person == null) {
            Message(
                if (unnamed.isEmpty()) "Everyone has a name" else "That was everyone",
                if (unnamed.isEmpty()) "New faces show up here after a scan."
                else "${unnamed.size} skipped and still unnamed.",
                Modifier.weight(1f),
            )
            if (unnamed.isNotEmpty()) {
                TextAction(
                    "Go through them again",
                    { skipped = longArrayOf() },
                    Modifier.align(Alignment.CenterHorizontally).padding(12.dp),
                )
            }
            return@Column
        }

        var value by remember(person.id) { mutableStateOf(TextFieldValue()) }
        val others = people.filter { it.id != person.id }
        val name = value.text.trim()
        val same = others.named(name)
        fun save() {
            if (same != null) onMerge(person.id, same.id) else if (name.isNotEmpty()) onRename(person.id, name)
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Portrait(crop(person.cover), Modifier.width(128.dp))
            person.faces.filter { it.id != person.cover.id }.sortedByDescending { it.score }.take(MORE_FACES)
                .forEach { Portrait(crop(it), Modifier.weight(1f, fill = false).width(56.dp)) }
        }
        Text(photoCount(person.photos.size), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        NameEntry(
            value,
            { value = it },
            others,
            crop,
            ::save,
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
        )
        if (same != null) Text("Saving adds these photos to ${same.label}.", Modifier.padding(horizontal = 16.dp))
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            TextAction("Hide", { onHide(person.id) }, filled = false)
            TextAction("Skip", { skipped += person.id }, filled = false)
            TextAction(if (same != null) "Merge" else "Save", ::save)
        }
    }
}

@Composable
private fun Portrait(file: File, modifier: Modifier) {
    AsyncImage(
        model = file,
        contentDescription = "Face",
        contentScale = ContentScale.Crop,
        modifier = modifier.aspectRatio(1f).clip(CircleShape).background(Theme.colors.surface),
    )
}
