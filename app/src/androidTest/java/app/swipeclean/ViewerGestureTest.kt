package app.swipeclean

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Color
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.swipeclean.core.data.Accent
import app.swipeclean.core.data.ThemeMode
import app.swipeclean.core.media.MediaItem
import app.swipeclean.feature.viewer.ViewerScreen
import app.swipeclean.ui.theme.AppTheme
import app.swipeclean.ui.theme.tokensFor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ViewerGestureTest {
    @get:Rule
    val compose = createComposeRule()

    private val resolver = InstrumentationRegistry.getInstrumentation().targetContext.contentResolver
    private val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

    // The app may always read what it created itself, so no permission is needed.
    private val photos = List(3) { index ->
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "gesture-test-$index.png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/SwipeCleanTest")
        }
        val uri = resolver.insert(collection, values)!!
        resolver.openOutputStream(uri)!!.use { out ->
            val bitmap = Bitmap.createBitmap(900, 1600, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(listOf(Color.RED, Color.GREEN, Color.BLUE)[index])
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        MediaItem(uri.lastPathSegment!!.toLong(), 1, "Test", 1000, index.toLong(), 0)
    }

    private val binned = mutableListOf<Long>()
    private var closed = 0
    private val likes = mutableListOf<Long>()
    private val viewed = mutableListOf<Long>()
    private var listed by mutableStateOf(emptyList<MediaItem>())

    @After
    fun removePhotos() {
        photos.forEach { resolver.delete(it.uri, null) }
    }

    private fun show() {
        listed = photos
        compose.setContent {
            AppTheme(tokensFor(ThemeMode.Dark, Accent.Cobalt)) {
                ViewerScreen(
                    photos = listed,
                    startId = photos[0].id,
                    canUndo = false,
                    // Like the app, a binned photo leaves the list.
                    onBin = { gone ->
                        binned += gone.id
                        listed = listed.filter { it.id != gone.id }
                    },
                    onUndo = { null },
                    onViewed = { viewed += it },
                    onClose = { closed++ },
                    onLike = { likes += it.id },
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(3000) // the full image loads off the test clock, and zoom gestures wait for it
    }

    private val viewer get() = compose.onNodeWithTag("viewer")

    @Test
    fun swipeUpBins() {
        show()
        viewer.performTouchInput { swipeUp(startY = centerY, endY = top) }
        compose.waitForIdle()
        assertEquals(listOf(photos[0].id), binned)
        assertEquals(0, closed)
    }

    /** A slow drag, so only the distance counts. */
    private fun dragUp(share: Float) {
        viewer.performTouchInput {
            swipe(Offset(centerX, bottom * 0.9f), Offset(centerX, bottom * (0.9f - share)), 2000)
        }
        compose.waitForIdle()
    }

    @Test
    fun slowDragShortOfHalfKeepsThePhoto() {
        show()
        dragUp(0.35f)
        assertEquals(emptyList<Long>(), binned)
    }

    @Test
    fun slowDragPastHalfBins() {
        show()
        dragUp(0.65f)
        assertEquals(listOf(photos[0].id), binned)
    }

    @Test
    fun binningMovesOnToTheNextPhoto() {
        show()
        repeat(2) {
            viewer.performTouchInput { swipeUp(startY = bottom * 0.9f, endY = top) }
            compose.waitForIdle()
        }
        assertEquals(listOf(photos[0].id, photos[1].id), binned)
        assertEquals(photos.map { it.id }, viewed)
    }

    @Test
    fun swipeDownShowsOptions() {
        show()
        viewer.performTouchInput { swipeDown(startY = centerY, endY = bottom) }
        compose.waitForIdle()
        compose.onNode(hasContentDescription("Tag people") and hasAnyAncestor(hasTestTag("actions"))).assertExists()
        assertEquals(0, closed)
        compose.onNode(hasContentDescription("Back to album") and hasAnyAncestor(hasTestTag("actions"))).performClick()
        compose.waitForIdle()
        assertEquals(1, closed)
        assertEquals(emptyList<Long>(), binned)
    }

    @Test
    fun swipeSidewaysOnlyBrowses() {
        show()
        viewer.performTouchInput { swipe(Offset(right * 0.9f, centerY), Offset(right * 0.1f, centerY), 150) }
        compose.waitForIdle()
        assertEquals(emptyList<Long>(), binned)
        assertEquals(0, closed)
    }

    @Test
    fun doubleTapLikes() {
        show()
        viewer.performTouchInput { doubleClick(center) }
        compose.waitForIdle()
        Thread.sleep(800)
        compose.waitForIdle()
        assertEquals(listOf(photos[0].id), likes)
        assertEquals(emptyList<Long>(), binned)
    }

    @Test
    fun zoomedPhotoCannotBeBinnedBySwiping() {
        show()
        viewer.performTouchInput {
            pinch(center - Offset(50f, 0f), center - Offset(300f, 0f), center + Offset(50f, 0f), center + Offset(300f, 0f))
        }
        compose.waitForIdle()
        Thread.sleep(800)
        viewer.performTouchInput { swipeUp(startY = centerY, endY = top) }
        compose.waitForIdle()
        assertEquals(emptyList<Long>(), binned)
    }

    private fun pullDown() {
        viewer.performTouchInput { swipeDown(startY = centerY, endY = bottom) }
        compose.waitForIdle()
    }

    @Test
    fun theActionBarActsOnThePhotoInView() {
        show()
        pullDown()
        viewer.performTouchInput { swipe(Offset(right * 0.9f, centerY), Offset(right * 0.1f, centerY), 150) }
        compose.waitForIdle()
        compose.onNode(hasContentDescription("Move to bin") and hasAnyAncestor(hasTestTag("actions"))).performClick()
        compose.waitForIdle()
        assertEquals(listOf(photos[1].id), binned)
    }

    @Test
    fun pushingUpPutsTheActionBarAwayWithoutBinning() {
        show()
        pullDown()
        viewer.performTouchInput { swipeUp(startY = centerY, endY = top) }
        compose.waitForIdle()
        compose.onNode(hasContentDescription("Tag people") and hasAnyAncestor(hasTestTag("actions"))).assertDoesNotExist()
        assertEquals(emptyList<Long>(), binned)
    }

    @Test
    fun theActionBarSaysWhereThePhotoIs() {
        show()
        pullDown()
        compose.waitUntil(3000) {
            compose.onAllNodes(hasText("SwipeCleanTest/gesture-test-0", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Test").assertExists()
    }
}
