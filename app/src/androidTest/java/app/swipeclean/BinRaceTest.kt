package app.swipeclean

import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Bundle
import android.provider.MediaStore
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.swipeclean.core.bin.BinRepository
import app.swipeclean.core.data.AppDatabase
import app.swipeclean.core.media.MediaSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

private const val COUNT = 200

/** Reconciling while a large batch is still moving must not lose any record. */
@RunWith(AndroidJUnit4::class)
class BinRaceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = context.contentResolver
    private val media = MediaSource(resolver)
    private val db = Room.inMemoryDatabaseBuilder<AppDatabase>(context).setDriver(BundledSQLiteDriver()).build()
    private val bin = BinRepository(db.bin(), media)

    private val uris = List(COUNT) { index ->
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "race-$index.png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/SwipeCleanTest")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL), values)!!
        resolver.openOutputStream(uri)!!.use {
            Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        uri
    }

    @After
    fun clean() {
        val includeTrashed = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) }
        uris.forEach { resolver.delete(it, includeTrashed) }
        db.close()
    }

    @Test
    fun allRecordsSurviveReconcilingDuringTheMove() = runBlocking {
        val ids = uris.map { it.lastPathSegment!!.toLong() }.toSet()
        bin.stage(media.images().filter { it.id in ids })

        val reconciling = launch(Dispatchers.Default) { while (isActive) bin.reconcile() }
        uris.forEach {
            resolver.update(it, ContentValues().apply { put(MediaStore.MediaColumns.IS_TRASHED, 1) }, null)
        }
        reconciling.cancel()
        reconciling.join()
        bin.reconcile()

        val entries = bin.entries.first()
        assertEquals(COUNT, entries.size)
        assertEquals(COUNT, entries.count { it.trashedAt != null })
    }
}
