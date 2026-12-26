package app.swipeclean

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.swipeclean.core.data.Accent
import app.swipeclean.core.data.ThemeMode
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.SortOrder
import app.swipeclean.feature.grid.GridScreen
import app.swipeclean.feature.grid.SelectableGrid
import app.swipeclean.ui.theme.AppTheme
import app.swipeclean.ui.theme.tokensFor
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GridGestureTest {
    @get:Rule
    val compose = createComposeRule()

    // The pictures need not exist: only the touches are under test.
    private val photos = List(12) { MediaItem(it + 1L, 1, "Test", 1000, it.toLong(), 0) }
    private val opened = mutableListOf<Long>()
    private val binned = mutableListOf<Long>()
    private val liked = mutableListOf<Long>()
    private var columns by mutableIntStateOf(3)

    private fun show() {
        compose.setContent {
            AppTheme(tokensFor(ThemeMode.Dark, Accent.Cobalt)) {
                GridScreen(
                    title = "Test",
                    photos = photos,
                    sort = SortOrder.Newest,
                    columns = columns,
                    scrollTo = null,
                    canUndo = false,
                    onColumns = { columns = it },
                    onSort = {},
                    onOpen = { opened += it.id },
                    onBin = { list -> binned += list.map { it.id } },
                    onUndo = {},
                    onFindSimilar = {},
                    onLike = { list -> liked += list.map { it.id } }, onTag = {},
                    status = null,
                    onBack = {},
                )
            }
        }
    }

    private val grid get() = compose.onNodeWithTag("grid")

    /** The middle of a tile in a three column grid. */
    private fun cell(width: Int, column: Int, row: Int) = Offset(width / 3f * (column + 0.5f), width / 3f * (row + 0.5f))

    /** A line between stretches takes a row of its own, which must not shift what a touch picks. */
    @Test
    fun aTapPastALineOpensThePhotoUnderIt() {
        compose.setContent {
            AppTheme(tokensFor(ThemeMode.Dark, Accent.Cobalt)) {
                SelectableGrid(
                    items = photos,
                    key = { it.id },
                    state = rememberLazyGridState(),
                    columns = 3,
                    onColumns = {},
                    selected = emptySet(),
                    onSelected = {},
                    onOpen = { opened += it.id },
                    onHold = { _, _ -> },
                    heading = { if (it.id <= 2) "First" else "Second" },
                ) { _, _, tileModifier -> Box(tileModifier.testTag("tile")) }
            }
        }
        compose.onAllNodesWithTag("tile")[2].performClick()
        compose.onAllNodesWithTag("tile")[2].performTouchInput { click() }
        compose.waitForIdle()
        assertEquals(3L, opened.last())
    }

    @Test
    fun tapOpens() {
        show()
        grid.performTouchInput { click(cell(width, 1, 0)) }
        compose.waitForIdle()
        assertEquals(listOf(2L), opened)
    }

    @Test
    fun holdAndDragSelectsARange() {
        show()
        grid.performTouchInput {
            down(cell(width, 1, 0))
            advanceEventTime(1000)
            moveTo(cell(width, 2, 0))
            moveTo(cell(width, 1, 1))
            up()
        }
        compose.onNodeWithText("4 selected").assertExists()
        compose.onNodeWithContentDescription("Bin").performClick()
        compose.waitForIdle()
        assertEquals(listOf(2L, 3L, 4L, 5L), binned)
        assertEquals(emptyList<Long>(), opened)
    }

    @Test
    fun holdAndReleaseOpensAMenu() {
        show()
        grid.performTouchInput {
            down(cell(width, 1, 0))
            advanceEventTime(1000)
            up()
        }
        compose.onNodeWithText("Like").performClick()
        compose.waitForIdle()
        assertEquals(listOf(2L), liked)
        compose.onNodeWithText("1 selected").assertDoesNotExist()
    }

    @Test
    fun tappingAnotherPhotoAfterAHoldAddsIt() {
        show()
        grid.performTouchInput {
            down(cell(width, 1, 0))
            advanceEventTime(1000)
            up()
        }
        compose.onNodeWithText("Like").assertExists()
        grid.performTouchInput { click(cell(width, 0, 0)) }
        compose.onNodeWithText("2 selected").assertExists()
    }

    @Test
    fun pinchChangesTheColumns() {
        show()
        grid.performTouchInput {
            pinch(center - Offset(300f, 0f), center - Offset(100f, 0f), center + Offset(300f, 0f), center + Offset(100f, 0f))
        }
        compose.waitForIdle()
        assert(columns > 3) { "columns stayed at $columns" }
        assertEquals(emptyList<Long>(), opened)
    }
}
