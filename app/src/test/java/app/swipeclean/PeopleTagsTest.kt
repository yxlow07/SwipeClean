package app.swipeclean

import app.swipeclean.core.faces.Person
import app.swipeclean.core.faces.Tag
import app.swipeclean.core.media.MediaItem
import app.swipeclean.feature.people.peopleOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PeopleTagsTest {
    @Test
    fun someoneOnlyTaggedIsAPersonWithoutACover() {
        val photo = MediaItem(5, 1, "A", 1, 0, 0)
        val ann = peopleOf(listOf(Person(1, name = "Ann")), emptyList(), listOf(photo), 0.04f, listOf(Tag(5, 1), Tag(99, 1)))
        assertEquals(listOf(5L), ann.single().photos.map { it.id })
        assertNull(ann.single().cover)
    }
}
