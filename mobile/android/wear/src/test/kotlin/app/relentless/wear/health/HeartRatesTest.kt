package app.relentless.wear.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Each set's heart rate, and the session's, from the readings (FR-WATCH-08). Made-up readings. */
class HeartRatesTest {
    private val t0 = 1_800_000_000_000L

    @Test
    fun aSetCountsFromTheEndOfTheRestBeforeItToDone() {
        val rates = HeartRates()
        // The rest: 100s. The set: 120, 130, 141. After Done: 150.
        listOf(98.0, 101.0, 120.0, 130.0, 141.0, 150.0).forEachIndexed { i, bpm -> rates.add(t0 + i * 1000L, bpm) }
        assertEquals(Heart(avg = 130, max = 141), rates.over(t0 + 2000, t0 + 4000))
    }

    @Test
    fun theSessionCountsEveryReading() {
        val rates = HeartRates()
        listOf(100.0, 120.0, 140.0).forEachIndexed { i, bpm -> rates.add(t0 + i * 1000L, bpm) }
        assertEquals(Heart(avg = 120, max = 140), rates.session())
        assertEquals(140, rates.latest)
    }

    @Test
    fun readingsInABatchOutOfOrderOrRepeatedCountOnce() {
        val rates = HeartRates()
        rates.add(t0 + 2000, 130.0)
        rates.add(t0, 110.0)
        rates.add(t0 + 1000, 120.0)
        rates.add(t0 + 1000, 120.0)
        assertEquals(Heart(avg = 120, max = 130), rates.session())
        assertEquals(130, rates.latest)
    }

    @Test
    fun aSensorsSlipIsPassedOverAndNoReadingsGiveNothing() {
        val rates = HeartRates()
        assertNull(rates.session())
        rates.add(t0, 0.0)
        rates.add(t0 + 1000, 400.0)
        rates.add(t0 + 2000, Double.NaN)
        assertNull(rates.over(t0, t0 + 5000))
    }
}
