package app.relentless.wear.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** One click of the bezel or crown moves a figure one step, never more (FR-WATCH-04). */
class BezelClicksTest {
    private val unit = 48f
    private fun clicks() = BezelClicks(unit)

    @Test
    fun aClickSentAsOneEventIsOneStep() {
        val bezel = clicks()
        assertEquals(listOf(1, 1, -1, 1), listOf(unit, unit, -unit, unit).mapIndexed { i, p -> bezel.of(p, i * 200L) })
    }

    @Test
    fun aClickSplitIntoQuartersIsOneStep() {
        val bezel = clicks()
        assertEquals(listOf(0, 0, 0, 1, 0, 0, 0, 1), List(8) { bezel.of(unit / 4, it * 60L) })
    }

    @Test
    fun aBurstOfEventsForOneClickIsOneStep() {
        val bezel = clicks()
        // Four whole units within a few milliseconds: one click.
        assertEquals(listOf(1, 0, 0, 0), List(4) { bezel.of(unit, 1000L + it * 5) })
        assertEquals(1, bezel.of(unit, 1200L))
    }

    @Test
    fun aBigScrollIsStillOneStep() {
        assertEquals(1, clicks().of(unit * 4, 0L))
    }

    @Test
    fun turningBackCountsAtOnce() {
        val bezel = clicks()
        assertEquals(1, bezel.of(unit, 1000L))
        assertEquals(-1, bezel.of(-unit, 1010L))
    }

    @Test
    fun aHairUnderAWholeClickStillCounts() {
        assertEquals(1, clicks().of(unit * 0.99f, 0L))
    }
}
