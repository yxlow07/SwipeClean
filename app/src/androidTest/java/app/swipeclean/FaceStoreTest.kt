package app.swipeclean

import android.graphics.Bitmap
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.platform.app.InstrumentationRegistry
import app.swipeclean.core.data.AppDatabase
import app.swipeclean.core.data.Features
import app.swipeclean.core.faces.Face
import app.swipeclean.core.faces.FaceStore
import app.swipeclean.core.faces.FoundFace
import app.swipeclean.core.faces.Person
import app.swipeclean.core.faces.toBytes
import app.swipeclean.core.media.MediaItem
import app.swipeclean.feature.people.peopleOf
import java.io.File
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.flow.first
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

    /** A face the harder look turned up. */
    private fun found(degrees: Double, score: Float = 0.6f, size: Float = 0.01f): FoundFace {
        val radians = Math.toRadians(degrees)
        val vector = FloatArray(64) { ((if (it % 2 == 0) cos(radians) else sin(radians)) / sqrt(32.0)).toFloat() }
        return FoundFace(0.1f, 0.1f, 0.2f, 0.2f, score, size, vector)
    }

    private suspend fun claim(photo: Long, person: Long, vararg faces: FoundFace) =
        store.claim(photo, person, faces.toList(), 0.25f) { _, _ -> }

    /** Three faces near 0 degrees, named Ann. */
    private suspend fun ann(): Long {
        val ann = dao.insert(Person())
        List(3) { face(it * 5.0, ann) }
        store.rename(ann, "Ann")
        return ann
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

    @Test
    fun aTaggedFaceNobodyHasClaimedBecomesTheirs() = runBlocking {
        val ann = ann()
        val there = face(20.0, dao.insert(Person()))
        store.tag(listOf(20L), ann)
        claim(20L, ann)
        assertEquals(ann, who(there))
        assertEquals(true, dao.tags().single().looked)
    }

    @Test
    fun someoneElsesNamedFaceIsNotTaken() = runBlocking {
        val ann = ann()
        val bob = dao.insert(Person())
        val his = face(30.0, bob)
        store.rename(bob, "Bob")
        store.tag(listOf(30L), ann)
        claim(30L, ann)
        assertEquals(bob, who(his))
    }

    @Test
    fun aMissedFaceIsAddedAndShownDespiteTheSizeSlider() = runBlocking {
        val ann = ann()
        store.tag(listOf(99L), ann)
        claim(99L, ann, found(180.0), found(4.0))
        val added = dao.facesOf(99L).single()
        assertEquals(ann, added.personId)
        val photo = MediaItem(99L, 1L, "a", 1L, 1L, 1L)
        val shown = peopleOf(dao.people(), store.faces.first(), listOf(photo), 0.04f, dao.tags())
        assertEquals(listOf(added.id), shown.single { it.id == ann }.faces.map { it.id })
        // Too faint to judge other faces by.
        assertEquals(3, store.vectors().size)
    }

    @Test
    fun nothingIsClaimedForAStrangerAWithdrawnTagOrARejectedFace() = runBlocking {
        val ann = ann()
        store.tag(listOf(99L), ann)
        claim(99L, ann, found(180.0))
        assertEquals(0, dao.facesOf(99L).size)

        // Untagged while the photo was being searched.
        store.untag(listOf(99L), ann)
        claim(99L, ann, found(4.0))
        assertEquals(0, dao.facesOf(99L).size)

        val wrong = face(40.0, ann)
        store.remove(listOf(wrong), ann)
        store.tag(listOf(40L), ann)
        claim(40L, ann)
        assertNotEquals(ann, who(wrong))
    }

    @Test
    fun someoneNewGetsTheOneClearFaceAndOtherPhotosAreLookedAtAgain() = runBlocking {
        store.tagName(listOf(98L, 99L), "Cat")
        val cat = dao.people().single().id
        // Nothing to compare with and two clear faces: left alone.
        claim(98L, cat, found(0.0, score = 0.9f), found(90.0, score = 0.9f))
        assertEquals(0, dao.facesOf(98L).size)
        // One clear face beside a faint one is not in doubt.
        claim(99L, cat, found(45.0, score = 0.9f, size = 0.2f), found(120.0, score = 0.5f))
        assertEquals(cat, dao.facesOf(99L).single().personId)
        assertEquals(false, dao.tags().single { it.mediaId == 98L }.looked)
    }

    @Test
    fun aMergedNumberedGroupCanBeClaimedButAStarredOneCannot() = runBlocking {
        val ann = ann()
        val merged = dao.insert(Person())
        val starred = dao.insert(Person())
        val first = face(20.0, merged)
        val second = face(25.0, starred)
        dao.lock(listOf(merged))
        store.setFavourite(starred, true)
        store.tag(listOf(20L, 25L), ann)
        claim(20L, ann)
        claim(25L, ann)
        assertEquals(ann, who(first))
        assertEquals(starred, who(second))
    }

    @Test
    fun aRescanOnlyMergesUnnamedGroups() = runBlocking {
        val ann = ann()
        val one = dao.insert(Person())
        val two = dao.insert(Person())
        val hidden = dao.insert(Person(hidden = true))
        val starred = dao.insert(Person(favourite = true))
        val first = face(2.0, one)
        val second = face(4.0, one)
        val third = face(6.0, two)
        val unseen = face(3.0, hidden)
        val loved = face(5.0, starred)

        assertEquals(1, store.mergeUnnamed(0.35f))
        assertEquals(listOf(one, one, one), listOf(first, second, third).map { who(it) })
        assertEquals(listOf(hidden, starred), listOf(unseen, loved).map { who(it) })
        assertEquals(3, dao.faces().count { it.personId == ann })
        assertEquals(setOf(third), store.faces.first().filter { it.fresh }.mapTo(HashSet()) { it.id })
    }

    @Test
    fun aFaceYouTurnedAwayIsNotMergedByARescan() = runBlocking {
        val ann = ann()
        val removed = face(3.0, ann)
        store.remove(listOf(removed), ann)
        val apart = who(removed)
        face(4.0, dao.insert(Person()))

        assertEquals(0, store.mergeUnnamed(0.35f))
        assertEquals(apart, who(removed))
    }

    @Test
    fun aFavouriteStaysOneThroughAMerge() = runBlocking {
        val ann = ann()
        val other = dao.insert(Person())
        store.setFavourite(other, true)
        // Kept with nothing left to show, and listed without a name or number.
        assertEquals(true, dao.people().any { it.id == other && it.favourite })
        store.merge(other, ann)
        assertEquals(true, dao.people().single { it.id == ann }.favourite)
    }

    @Test
    fun aRemovedFaceWaitsAsAnUnnamedPersonThroughRegrouping() = runBlocking {
        val ann = ann()
        // Looks just like Ann's other faces, so only your word keeps it apart.
        val face = dao.facesFor(ann).first().id
        store.remove(listOf(face), ann)
        val other = who(face)
        regroup()
        assertEquals(other, who(face))
        val person = dao.people().single { it.id == other }
        assertEquals(null, person.name)
        assertNotEquals(null, person.number)
    }

    @Test
    fun puttingBackARemovedPhotoRestoresTheFaceAndTagAndLeavesNobodyExtra() = runBlocking {
        val ann = ann()
        val face = dao.facesFor(ann).first { it.mediaId == 5L }.id
        store.tag(listOf(5L, 99L), ann)
        val tags = dao.tags().toSet()
        val removed = store.untag(listOf(5L, 99L), ann)!!
        assertNotEquals(ann, who(face))

        store.putBack(removed)
        assertEquals(ann, who(face))
        assertEquals(tags, dao.tags().toSet())
        assertEquals(0, dao.rejections().size)
        assertEquals(listOf(ann), dao.people().map { it.id })
    }

    @Test
    fun puttingBackManyFacesDropsTheGroupTheyMadeAndBringsBackSomeoneUnnamed() = runBlocking {
        val someone = dao.insert(Person())
        val faces = List(3) { face(it * 5.0, someone) }
        // Nothing keeps an unnamed, unnumbered person with no faces.
        val removed = store.remove(faces, someone)!!
        assertNotEquals(listOf(someone), dao.people().map { it.id })

        store.putBack(removed)
        assertEquals(List(3) { someone }, faces.map { who(it) })
        assertEquals(listOf(someone), dao.people().map { it.id })
        assertEquals(0, dao.rejections().size)
    }

    @Test
    fun lookingAtSomeoneClearsOnlyTheirNewMarks() = runBlocking {
        val one = dao.insert(Person())
        val two = dao.insert(Person())
        val mine = face(1.0, one)
        val theirs = face(2.0, two)
        dao.markFresh(listOf(mine, theirs))

        store.seen(one)
        assertEquals(listOf(theirs), dao.faces().filter { it.fresh }.map { it.id })
    }

    @Test
    fun breakingUpAGroupLeavesEachFaceOnItsOwn() = runBlocking {
        val ann = ann()

        store.breakUp(ann)

        val faces = dao.faces()
        assertEquals(3, faces.map { it.personId }.toSet().size)
        assertEquals(false, faces.any { it.byHand })
        assertEquals(listOf(null, null, null), dao.people().map { it.name })
        // Nothing stops a rescan from putting the ones that are alike together again.
        assertEquals(2, store.mergeUnnamed(0.35f))
    }

    @Test
    fun missingFacePicturesAreSavedAgain() = runBlocking {
        face(1.0, dao.insert(Person()))
        val photo = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)

        store.restoreCrops { photo }

        val saved = store.crop(dao.faces().single().crop)
        assertEquals(true, saved.isFile && saved.length() > 0)
        saved.delete()
        Unit
    }

    @Test
    fun clearingTheIndexesKeepsNamesAndFaces() = runBlocking {
        val ann = dao.insert(Person(name = "Ann"))
        face(1.0, ann)
        database.features().upsert(listOf(Features(1, 1, 0, 0f, ByteArray(8), ByteArray(4), ByteArray(2))))
        assertEquals(14L, database.features().bytes())

        database.features().clear()
        database.search().clearLooks()
        database.search().clearTexts()

        assertEquals(0L, database.features().bytes())
        assertEquals(0L, database.search().bytes())
        assertEquals(listOf("Ann"), dao.people().map { it.name })
        assertEquals(1, dao.counts().single().faces)
    }
}
