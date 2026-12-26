package app.swipeclean

import app.swipeclean.core.data.faceMatchFrom
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsTest {
    @Test
    fun anOlderLooserStrictnessIsTightenedOnce() {
        assertEquals(0.35f, faceMatchFrom(saved = null, older = 0.30f))
        assertEquals(0.40f, faceMatchFrom(saved = null, older = 0.40f))
        assertEquals(0.35f, faceMatchFrom(saved = null, older = null))
        // Once set again, your choice holds, looser or not.
        assertEquals(0.28f, faceMatchFrom(saved = 0.28f, older = 0.30f))
    }
}
