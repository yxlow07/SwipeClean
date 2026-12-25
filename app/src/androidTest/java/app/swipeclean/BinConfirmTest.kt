package app.swipeclean

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.swipeclean.core.media.MediaItem
import app.swipeclean.feature.bin.BinPhoto
import app.swipeclean.feature.bin.BinScreen
import app.swipeclean.core.data.Accent
import app.swipeclean.core.data.ThemeMode
import app.swipeclean.ui.theme.AppTheme
import app.swipeclean.ui.theme.tokensFor
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class BinConfirmTest {
    @get:Rule
    val compose = createComposeRule()

    private val restored = mutableListOf<Set<Long>>()
    private val deleted = mutableListOf<Set<Long>>()

    private fun show() = compose.setContent {
        AppTheme(tokensFor(ThemeMode.Dark, Accent.Cobalt)) {
            BinScreen(
                photos = listOf(BinPhoto(MediaItem(1, 1, "A", 1, 0, 0), 3), BinPhoto(MediaItem(2, 1, "A", 1, 0, 0), 3)),
                canManageMedia = true,
                partialAccess = false,
                onMove = {},
                onRestore = { restored += it },
                onDelete = { deleted += it },
                onAllowSilent = {},
            )
        }
    }

    private fun hold(label: String, millis: Long) {
        val button = compose.onNodeWithTag("hold")
        compose.onNodeWithText(label).assertExists()
        compose.mainClock.autoAdvance = false
        button.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(millis)
        // A full hold closes the dialog, and the button with it.
        if (millis < 3000) button.performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    @Test
    fun deleteAllNeedsAThreeSecondHold() {
        show()
        compose.onNodeWithText("Delete all").performClick()
        hold("Hold to delete all", 2000)
        assertEquals(emptyList<Set<Long>>(), deleted)
        hold("Hold to delete all", 3500)
        assertEquals(listOf(setOf(1L, 2L)), deleted)
    }

    @Test
    fun restoreAllNeedsAThreeSecondHold() {
        show()
        compose.onNodeWithText("Restore all").performClick()
        compose.onNodeWithText("Hold to restore all").performClick()
        assertEquals(emptyList<Set<Long>>(), restored)
        hold("Hold to restore all", 3500)
        assertEquals(listOf(setOf(1L, 2L)), restored)
    }
}
