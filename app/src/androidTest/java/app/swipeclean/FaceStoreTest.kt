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
import kotlin.math.sqrt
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
        val vector = FloatArray(64) { ((if (it % 2 == 0) cos(radians) else sin(radians)) / sqrt(32.0)).toFloat() }
        return dao.insert(
            Face(
                mediaId = degrees.toLong(), left = 0f, top = 0f, right = 1f, bottom = 1f, score = 1f, size = 0.2f,
                embedding = vector.toBytes(), personId = person, crop = "none.jpg",
            ),
        )
    }

    private suspend fun who(face: Long) = dao.faces().first { it.id == face }.personId
    private suspend fun regroup() = store.regroup()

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
    fun tagsFollowTheirPersonAndNamesAreNotDoubled() = runBlocking {
        store.tagName(listOf(1L, 2L), "Ann")
        store.tagName(listOf(3L), "ann ")
        store.tagName(listOf(3L), "Bob")
        val (ann, bob) = dao.people().sortedBy { it.id }.map { it.id }
        assertEquals(listOf(1L, 2L, 3L), dao.tags().filter { it.personId == ann }.map { it.mediaId }.sorted())
        regroup()
        assertEquals(2, dao.people().size)

        store.merge(bob, ann)
        assertEquals(3, dao.tags().size)
        assertEquals(listOf(ann), dao.people().map { it.id })

        // Taking someone out of a photo removes the face found for them there too.
        val found = face(7.0, ann)
        store.tag(listOf(7L), ann)
        store.untag(listOf(7L, 1L), ann)
        assertNotEquals(ann, who(found))
        assertEquals(listOf(2L, 3L), dao.tags().map { it.mediaId }.sorted())
    }

    @Test
    fun aFullGroupingRunsOnlyWhenOwed() = runBlocking {
        store.forgetGrouping()
        val first = face(0.0, dao.insert(Person()))
        val second = face(5.0, dao.insert(Person()))
        store.groupIfDue(0.30f)
        assertEquals(who(first), who(second))

        // Faces that arrive later are left where they were put.
        val later = face(10.0, dao.insert(Person()))
        store.groupIfDue(0.30f)
        assertNotEquals(who(first), who(later))

        // A new strictness looks at everything again.
        store.groupIfDue(0.27f)
        assertEquals(who(first), who(later))
    }

    @Test
    fun correctionsHoldForPeopleWithoutNames() = runBlocking {
        val first = dao.insert(Person())
        val second = dao.insert(Person())
        val a = List(3) { face(it * 5.0, first) }
        val b = List(3) { face(180.0 + it * 5, second) }
        store.writing { store.number() }

        // Merging two that look nothing alike holds for both sides.
        store.merge(second, first)
        regroup()
        assertEquals(List(6) { first }, (a + b).map { who(it) })

        // A face taken out stays out, and the rest keep their person.
        store.remove(listOf(a[0]), first)
        regroup()
        assertNotEquals(first, who(a[0]))
        assertEquals(List(5) { first }, (a.drop(1) + b).map { who(it) })
    }

    @Test
    fun facesFoundAfterAnEditCanStillBePlacedAgain() = runBlocking {
        val ann = dao.insert(Person())
        List(3) { face(it * 5.0, ann) }
        store.rename(ann, "Ann")
        val wrong = face(180.0, ann)
        regroup()
        assertNotEquals(ann, who(wrong))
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
