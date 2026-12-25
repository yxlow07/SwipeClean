package app.swipeclean

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import app.swipeclean.core.faces.FaceRef
import app.swipeclean.core.faces.Person
import app.swipeclean.feature.people.NameDialog
import app.swipeclean.feature.people.PersonInfo
import app.swipeclean.core.data.Accent
import app.swipeclean.core.data.ThemeMode
import app.swipeclean.ui.theme.AppTheme
import app.swipeclean.ui.theme.tokensFor
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class NameDialogTest {
    @get:Rule
    val compose = createComposeRule()

    private fun named(id: Long, name: String) =
        PersonInfo(Person(id, name = name), listOf(FaceRef(id, id, id, 1f, 0.2f, "none.jpg")), emptyList())

    @Test
    fun pickingASuggestedNameMergesWithThatPerson() {
        var merged: Long? = null
        compose.setContent {
            AppTheme(tokensFor(ThemeMode.Dark, Accent.Cobalt)) {
                NameDialog(
                    current = "",
                    others = listOf(named(1, "Ann"), named(2, "Bob")),
                    crop = { File(it.crop) },
                    onDismiss = {},
                    onName = {},
                    onMerge = { merged = it.id },
                )
            }
        }
        compose.onNodeWithTag("name").performTextInput("an")
        compose.onNodeWithText("Bob").assertDoesNotExist()
        compose.onNodeWithText("Ann").performClick()
        compose.onNodeWithText("Merge").performClick()
        assertEquals(1L, merged)
    }
}
