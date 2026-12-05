package app.relentless.wear.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** A turn of the bezel or crown moves a figure one step a click (FR-WATCH-04). */
class BezelClicksTest {
    @Test
    fun aCrownsSmallScrollsAddUpToClicks() {
        val crown = BezelClicks(lowRes = false)
        assertEquals(listOf(0, 0, 1, 0, 1), listOf(12f, 12f, 12f, 12f, 12f).map(crown::of))
        assertEquals(-1, crown.of(-36f))
    }

    @Test
    fun aGalaxyWatchBezelIsOneClickAnEventWhateverItsSize() {
        val bezel = BezelClicks(lowRes = true)
        assertEquals(listOf(1, 1, -1, 1), listOf(4f, 120f, -2f, 0.5f).map(bezel::of))
        assertEquals(0, bezel.of(0f))
    }
}
