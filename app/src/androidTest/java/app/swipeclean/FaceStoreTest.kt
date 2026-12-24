package app.swipeclean

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.platform.app.InstrumentationRegistry
import app.swipeclean.core.data.AppDatabase
import app.swipeclean.core.faces.Face
import app.swipeclean.core.faces.FaceStore
import app.swipeclean.core.faces.Person
import app.swipeclean.core.faces.toBytes
import java.io.File
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Your corrections must outlast regrouping. Faces are points on a circle. */
class FaceStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = Room.inMemoryDatabaseBuilder<AppDatabase>(context)
        .setDriver(BundledSQLiteDriver())
        .build()
    private val store = FaceStore(database.faces(), File(context.cacheDir, "test-faces"))
    private val dao = store.dao

    @After
    fun close() = database.close()

    private suspend fun face(degrees: Double, person: Long): Long {
        val radians = Math.toRadians(degrees)
        val vector = floatArrayOf(cos(radians).toFloat(), sin(radians).toFloat())
        return dao.insert(
            Face(
                mediaId = degrees.toLong(), left = 0f, top = 0f, right = 1f, bottom = 1f, score = 1f,
                embedding = vector.toBytes(), personId = person, crop = "none.jpg",
            ),
        )
    }

    private suspend fun who(face: Long) = dao.faces().first { it.id == face }.personId
    private suspend fun regroup() = store.writing { store.regroup() }

    @Test
    fun namesMergesAndMovesSurviveRegrouping() = runBlocking {
        val ann = dao.insert(Person())
        val bob = dao.insert(Person())
        val a = List(3) { face(it * 5.0, ann) }
        val b = List(3) { face(180.0 + it * 5, bob) }
        store.writing { store.number() }
        store.rename(ann, "Ann")
        store.rename(bob, "Bob")
        regroup()
        assertEquals(listOf(ann, bob), listOf(who(a[0]), who(b[0])))

        // Moved by hand to someone who looks nothing alike: it stays there.
        store.move(listOf(a[0]), bob)
        regroup()
        assertEquals(bob, who(a[0]))

        // Told it is not Ann: it may go anywhere but back.
        store.remove(listOf(a[1]), ann)
        regroup()
        assertNotEquals(ann, who(a[1]))

        store.merge(bob, ann)
        regroup()
        assertEquals(List(3) { ann }, b.map { who(it) })
        assertEquals("Ann", dao.people().single { it.id == ann }.name)
    }

    @Test
    fun numbersAreGivenAtThreeFacesAndKept() = runBlocking {
        val first = dao.insert(Person())
        val second = dao.insert(Person())
        repeat(3) { face(it.toDouble(), first) }
        repeat(2) { face(90.0 + it, second) }
        store.writing { store.number() }
        assertEquals(listOf(1, null), listOf(first, second).map { id -> dao.people().single { it.id == id }.number })
        face(92.0, second)
        regroup()
        assertEquals(listOf(1, 2), listOf(first, second).map { id -> dao.people().single { it.id == id }.number })
    }
}
