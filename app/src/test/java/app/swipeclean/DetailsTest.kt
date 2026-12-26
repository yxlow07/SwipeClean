package app.swipeclean

import app.swipeclean.core.media.camera
import app.swipeclean.core.media.formatShutter
import org.junit.Assert.assertEquals
import org.junit.Test

class DetailsTest {
    @Test
    fun shutterSpeedsReadAsOnACamera() {
        assertEquals("1/125 s", formatShutter(0.008))
        assertEquals("2 s", formatShutter(2.0))
        assertEquals("0.6 s", formatShutter(0.6))
        assertEquals(null, formatShutter(0.0))
    }

    @Test
    fun theMakerIsNamedOnce() {
        assertEquals("Canon EOS R6", camera("Canon", "Canon EOS R6"))
        assertEquals("samsung SM-S908E", camera("samsung", "SM-S908E"))
        assertEquals(null, camera(null, null))
    }
}
