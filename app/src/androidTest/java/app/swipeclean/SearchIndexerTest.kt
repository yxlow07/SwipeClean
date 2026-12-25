package app.swipeclean

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.provider.MediaStore
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.platform.app.InstrumentationRegistry
import app.swipeclean.core.data.AppDatabase
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.search.PictureModel
import app.swipeclean.core.search.SearchIndexer
import app.swipeclean.core.search.unpacked
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Both passes with the real models, on a picture this test makes and removes. */
class SearchIndexerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = context.contentResolver
    private val database = Room.inMemoryDatabaseBuilder<AppDatabase>(context).setDriver(BundledSQLiteDriver()).build()

    private val uri = resolver.insert(
        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
        ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "search-test.png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/SwipeCleanTest")
        },
    )!!.also { uri ->
        val picture = Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 90f; color = Color.BLACK }
        Canvas(picture).apply {
            drawColor(Color.WHITE)
            drawText("Boarding pass", 100f, 300f, paint)
            drawText("Gate 42", 100f, 460f, paint)
        }
        resolver.openOutputStream(uri)!!.use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @After
    fun remove() {
        resolver.delete(uri, null, null)
        database.close()
    }

    @Test
    fun aPictureIsLookedAtAndReadOnce() = runBlocking {
        val id = uri.lastPathSegment!!.toLong()
        // The second does not exist, like a file that cannot be read.
        val photos = listOf(MediaItem(id, 1, "T", 1, 0, 1), MediaItem(Long.MAX_VALUE, 1, "T", 1, 0, 1))
        val dao = database.search()
        val indexer = SearchIndexer(resolver, dao)
        var passes = 0
        repeat(2) {
            indexer.look(photos, { passes++; PictureModel(context) }, { batch -> batch() }) { _, _ -> }
            indexer.read(photos, { batch -> batch() }) { _, _ -> }
        }
        // The second round found nothing to do, so no model was loaded for it.
        assertEquals(1, passes)
        val looks = dao.looks().associateBy { it.mediaId }
        assertEquals(512, looks.getValue(id).embedding.unpacked().size)
        assertEquals(0, looks.getValue(Long.MAX_VALUE).embedding.size)
        val text = dao.texts().single { it.mediaId == id }.text
        assertTrue("read: $text", text.contains("Boarding", ignoreCase = true) && text.contains("42"))
    }
}
