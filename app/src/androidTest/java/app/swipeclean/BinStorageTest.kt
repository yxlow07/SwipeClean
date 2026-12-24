package app.swipeclean

import android.content.ContentValues
import android.graphics.Bitmap
import android.provider.MediaStore
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.swipeclean.core.bin.BinRepository
import app.swipeclean.core.data.AppDatabase
import app.swipeclean.core.media.MediaItem
import app.swipeclean.core.media.MediaSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The bin against real Android storage. The photo is created by the app, so it can be
 * trashed here without a confirmation dialog.
 */
@RunWith(AndroidJUnit4::class)
class BinStorageTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = context.contentResolver
    private val media = MediaSource(resolver)
    private val db = Room.inMemoryDatabaseBuilder<AppDatabase>(context).setDriver(BundledSQLiteDriver()).build()
    private val bin = BinRepository(db.bin(), media)

    private val uri = resolver.insert(
        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
        ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "bin-test.png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/SwipeCleanTest")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        },
    )!!.also { uri ->
        resolver.openOutputStream(uri)!!.use {
            Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        // Publishing makes Android read the finished file before the test does.
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    }
    private val id = uri.lastPathSegment!!.toLong()

    @After
    fun clean() {
        resolver.delete(uri, android.os.Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) })
        db.close()
    }

    private fun setTrashed(trashed: Boolean) {
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_TRASHED, if (trashed) 1 else 0) }, null)
    }

    private suspend fun find(list: suspend () -> List<MediaItem>) = list().firstOrNull { it.id == id }

    @Test
    fun stagedThenTrashedThenRestored() = runBlocking {
        val photo = find(media::images)!!
        bin.stage(listOf(photo))
        bin.reconcile()
        assertNull(bin.entries.first().single().trashedAt)

        setTrashed(true)
        // The size and date must survive trashing, or the photo could never be deleted.
        val trashed = find(media::trashed)!!
        assertEquals(photo.sizeBytes, trashed.sizeBytes)
        assertEquals(photo.takenAt, trashed.takenAt)

        bin.reconcile()
        assertNotNull(bin.entries.first().single().trashedAt)
        assertNotNull(bin.deleteRequest(setOf(id)))

        setTrashed(false)
        assertNull("A restored photo must never be deleted", bin.deleteRequest(setOf(id)))
        bin.reconcile()
        assertEquals(0, bin.entries.first().size)
    }
}
