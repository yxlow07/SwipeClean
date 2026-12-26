package app.swipeclean

import app.swipeclean.core.faces.FaceRef
import app.swipeclean.core.faces.Person
import app.swipeclean.core.faces.Tag
import app.swipeclean.core.media.MediaItem
import app.swipeclean.feature.people.PersonInfo
import app.swipeclean.feature.people.peopleOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleTagsTest {
    @Test
    fun someoneOnlyTaggedIsAPersonWithoutACover() {
        val photo = MediaItem(5, 1, "A", 1, 0, 0)
        val ann = peopleOf(listOf(Person(1, name = "Ann")), emptyList(), listOf(photo), 0.04f, listOf(Tag(5, 1), Tag(99, 1)))
        assertEquals(listOf(5L), ann.single().photos.map { it.id })
        assertNull(ann.single().cover)
    }

    @Test
    fun aNumberAloneDoesNotListSomeoneWhoseGroupHasShrunk() {
        fun info(photos: Int, byHand: Boolean = false, name: String? = null) = PersonInfo(
            Person(1, name = name, number = 4),
            List(photos) { FaceRef(it.toLong(), it.toLong(), 1, 1f, 0.2f, "none.jpg", byHand) },
            List(photos) { MediaItem(it.toLong(), 1, "A", 1, 0, 0) },
        )
        assertFalse(info(1).listed)
        assertTrue(info(3).listed)
        // "Not this person" leaves a single face waiting for a name.
        assertTrue(info(1, byHand = true).listed)
        assertTrue(info(1, name = "Amy").listed)
    }
}
