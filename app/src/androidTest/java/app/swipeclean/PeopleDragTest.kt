package app.swipeclean

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import app.swipeclean.core.data.Accent
import app.swipeclean.core.data.ThemeMode
import app.swipeclean.core.faces.FaceRef
import app.swipeclean.core.faces.Person
import app.swipeclean.feature.people.PeopleScreen
import app.swipeclean.feature.people.PersonInfo
import app.swipeclean.ui.theme.AppTheme
import app.swipeclean.ui.theme.tokensFor
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PeopleDragTest {
    @get:Rule
    val compose = createComposeRule()

    private var merges = 0
    private var opened = 0
    private var starred: Pair<Long, Boolean>? = null

    private fun step(name: String) {
        android.util.Log.i("DragTest", name)
    }

    private fun show() {
        step("show")
        val people = List(60) { n ->
            val id = n + 1L
            PersonInfo(Person(id, name = "P$id"), List(3) { FaceRef(id * 10 + it, id, id, 1f, 0.2f, "none.jpg") }, emptyList())
        }
        compose.setContent {
            AppTheme(tokensFor(ThemeMode.Dark, Accent.Cobalt)) {
                PeopleScreen(
                    people, null, { File(it.crop) }, { opened++ }, { _, _ -> }, { _, _ -> merges++ }, { _, _ -> },
                    { id, favourite -> starred = id to favourite }, {}, {},
                )
            }
        }
        step("scroll to end")
        compose.onNodeWithTag("people").performScrollToIndex(59)
        step("scrolled")
        compose.mainClock.autoAdvance = false
    }

    private fun seen(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    /** Holds a tile low on the screen and carries it to [y], in small steps as a finger does. */
    private fun dragTo(y: (height: Int) -> Float) {
        val grid = compose.onNodeWithTag("people")
        grid.performTouchInput { down(Offset(width / 6f, height - 200f)) }
        step("down")
        compose.mainClock.advanceTimeBy(800)
        step("held")
        for (step in 1..20) {
            grid.performTouchInput { moveTo(Offset(width / 6f, height - 200f + (y(height) - (height - 200f)) * step / 20)) }
            compose.mainClock.advanceTimeByFrame()
        }
        step("moved")
        compose.mainClock.advanceTimeBy(8000)
        step("waited")
    }

    private fun holdsAtTheTop(y: Float) {
        show()
        assertTrue(!seen("P1"))
        dragTo { y }
        assertEquals("the drag ended by itself", false, seen("Merge these two?"))
        assertTrue("did not scroll to the first person", seen("P1"))
    }

    @Test
    fun holdingJustInsideTheTopScrolls() = holdsAtTheTop(40f)

    @Test
    fun holdingAboveTheGridScrolls() = holdsAtTheTop(-120f)

    @Test
    fun aDoubleTapFavouritesAndASingleTapOpens() {
        show()
        compose.mainClock.autoAdvance = true
        val grid = compose.onNodeWithTag("people")
        grid.performTouchInput { doubleClick(Offset(width / 6f, height - 200f)) }
        compose.waitForIdle()
        assertEquals(true, starred?.second)
        assertEquals(0, opened)
        grid.performTouchInput { click(Offset(width / 6f, height - 200f)) }
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
        assertEquals(1, opened)
    }

    @Test
    fun aTouchTakenAwayMergesNobody() {
        show()
        dragTo { it / 2f }
        compose.onNodeWithTag("people").performTouchInput { cancel() }
        compose.mainClock.advanceTimeBy(500)
        assertEquals(false, seen("Merge these two?"))
        assertEquals(0, merges)
    }
}
