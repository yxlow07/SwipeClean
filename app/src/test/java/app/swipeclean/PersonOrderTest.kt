package app.swipeclean

import app.swipeclean.core.media.PersonSort
import app.swipeclean.feature.people.stretch
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PersonOrderTest {
    // Mid-month, so that no time zone moves either into another.
    private val june = 1_781_524_800_000L
    private val july = june + 30L * 24 * 3600 * 1000

    @Test
    fun linesFollowTheMonthTakenOrTheDayAdded() {
        assertEquals("June 2026", stretch(PersonSort.Newest, june, july, Locale.US))
        assertEquals("July 2026", stretch(PersonSort.Oldest, july, june, Locale.US))
        assertEquals("Added 15 July 2026", stretch(PersonSort.Added, june, july, Locale.US))
        assertEquals("Added earlier", stretch(PersonSort.Added, june, 0, Locale.US))
        assertNull(stretch(PersonSort.Largest, june, july, Locale.US))
    }
}
