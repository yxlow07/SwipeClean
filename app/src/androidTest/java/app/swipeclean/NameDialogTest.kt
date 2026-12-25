package app.swipeclean

import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import app.swipeclean.core.faces.FaceRef
import app.swipeclean.core.faces.Person
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import app.swipeclean.feature.people.NameDialog
import app.swipeclean.feature.people.NamingScreen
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
    fun theNamingPageShowsUnnamedPeopleAndEveryName() {
        var renamed: Pair<Long, String>? = null
        var single: Pair<List<Long>, String>? = null
        val unnamed = PersonInfo(
            Person(99, number = 1),
            List(3) { FaceRef(100L + it, 100L + it, 99, 1f, 0.2f, "none.jpg") },
            emptyList(),
        )
        compose.setContent {
            AppTheme(tokensFor(ThemeMode.Dark, Accent.Cobalt)) {
                NamingScreen(
                    people = listOf(unnamed) + List(20) { named(it + 1L, "Person$it") },
                    crop = { File(it.crop) },
                    onRename = { id, name -> renamed = id to name },
                    onMerge = { _, _ -> },
                    onNameFaces = { faces, name -> single = faces to name },
                    onHide = {},
                    onBack = {},
                )
            }
        }
        // Every name can be reached, not only the first few.
        compose.onNodeWithTag("suggestions").performScrollToNode(hasText("Person19"))
        compose.onNodeWithText("Person19").assertExists()
        compose.onNodeWithTag("name").performTextInput("Zed")
        compose.onNodeWithText("Save").performClick()
        assertEquals(99L to "Zed", renamed)

        // Picking out one face names that one alone.
        compose.onNodeWithTag("face 101").performClick()
        compose.onNodeWithTag("name").performTextReplacement("Kim")
        compose.onNodeWithText("Save").performClick()
        assertEquals(listOf(101L) to "Kim", single)
    }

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
