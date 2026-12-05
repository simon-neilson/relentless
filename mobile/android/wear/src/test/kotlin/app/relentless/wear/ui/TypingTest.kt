package app.relentless.wear.ui

import app.relentless.wear.session.Figures
import org.junit.Assert.assertEquals
import org.junit.Test

/** The number pad and the timed set's clock (FR-WATCH-03, FR-WATCH-04). */
class TypingTest {
    private fun type(field: Field, vararg keys: String) = keys.fold("") { t, k -> Typing.press(t, k, field) }

    @Test
    fun aWeightTakesTwoPlacesAndRepsNone() {
        assertEquals("62.5", type(Field.WEIGHT, "6", "2", ".", "5"))
        assertEquals("1.25", type(Field.WEIGHT, "1", ".", "2", "5", "7"))
        assertEquals("0.5", type(Field.WEIGHT, ".", "5"))
        assertEquals("12", type(Field.REPS, "1", ".", "2"))
        assertEquals("8", type(Field.REPS, "0", "8"))
    }

    @Test
    fun backTakesOffTheLastAndTooManyDigitsStop() {
        assertEquals("6", type(Field.WEIGHT, "6", "2", Typing.BACK))
        assertEquals("123456", type(Field.COUNT, "1", "2", "3", "4", "5", "6", "7"))
    }

    @Test
    fun whatWasTypedReplacesTheFigureAndNothingTypedLeavesIt() {
        val f = Figures(load = 60.0, reps = 8)
        assertEquals(Figures(load = 62.5, reps = 8), Typing.typed(f, Field.WEIGHT, "62.5"))
        assertEquals(Figures(load = 60.0, reps = 10), Typing.typed(f, Field.REPS, "10"))
        assertEquals(f, Typing.typed(f, Field.REPS, ""))
    }

    @Test
    fun theClockCountsDownToItsTimeThenUp() {
        assertEquals(45, Typing.clock(0, 45))
        assertEquals(5, Typing.clock(40, 45))
        assertEquals(45, Typing.clock(45, 45))
        assertEquals(50, Typing.clock(50, 45))
        // With no time to aim for, it counts up.
        assertEquals(12, Typing.clock(12, null))
    }

    @Test
    fun repsInReserveAreKeptAsRpe() {
        assertEquals(8.0, EffortScale.RIR.toRpe(2.0), 0.0)
        assertEquals(8.5, EffortScale.RPE.toRpe(8.5), 0.0)
        assertEquals(EffortScale.RIR, EffortScale.of("rir"))
    }
}
