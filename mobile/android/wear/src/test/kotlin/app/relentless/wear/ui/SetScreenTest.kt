package app.relentless.wear.ui

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.wear.compose.material3.AppScaffold
import app.relentless.wear.link.Exercise
import app.relentless.wear.link.Place
import app.relentless.wear.link.Session
import app.relentless.wear.link.SetRow
import app.relentless.wear.session.Figures
import app.relentless.wear.session.WatchState
import app.relentless.wear.session.WatchView
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Weight and reps change by touch on every watch (FR-WATCH-04): − and + move the ringed figure, and
 * tapping the ringed figure opens the number pad, whether or not a bezel turns. Made-up figures.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w227dp-h227dp-small-notlong-round-watch-xhdpi-keyshidden-nonav")
class SetScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val exercise = Exercise(id = "entry-a", name = "Press", weightUnit = "KG", sets = listOf(SetRow(setNo = 1)))
    private var logged: Figures? = null

    private fun show() = rule.setContent {
        RelentlessTheme {
            AppScaffold {
                SetScreen(exercise, exercise.sets[0], Figures(load = 60.0, reps = 8), chip = null, onDone = { logged = it })
            }
        }
    }

    @Test
    fun minusAndPlusMoveTheRingedFigure() {
        show()
        rule.onNodeWithText("+").performClick()
        rule.onNodeWithText("+").performClick()
        // A tap rings reps; − takes one off.
        rule.onNodeWithText("8").performClick()
        rule.onNodeWithText("−").performClick()
        rule.onNodeWithText("Done").performClick()
        assertEquals(65.0, logged!!.load!!, 1e-9)
        assertEquals(7, logged!!.reps)
    }

    @Test
    fun tappingTheRingedFigureOpensThePad() {
        show()
        rule.onNodeWithText("60").performClick()
        rule.onNodeWithText("7").performClick()
        rule.onNodeWithText("2").performClick()
        rule.onNodeWithText("OK").performClick()
        rule.onNodeWithText("Done").performClick()
        assertEquals(72.0, logged!!.load!!, 1e-9)
        assertEquals(8, logged!!.reps)
    }

    /**
     * In the app the set shares a pager with the exercises list: the bezel turns the set's figure,
     * not the list on the page out of view.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun theBezelTurnsTheFigureOnTheSetInView() {
        val session = Session(id = "w-1", exercises = listOf(exercise.copy(sets = listOf(SetRow(setNo = 1), SetRow(setNo = 2)))), at = Place(0, 1))
        val actions = object : WatchActions {
            override fun done(exercise: Int, setNo: Int, figures: Figures) { logged = figures }
            override fun changeRest(by: Int) {}
            override fun skipRest() {}
            override fun restEnded() {}
            override fun open(exercise: Int) {}
            override fun addSet(exercise: Int, again: Boolean) {}
            override fun finish() {}
        }
        rule.setContent { WatchApp(WatchState(WatchView(session, Place(0, 1))), phoneNear = true, actions = actions) }
        rule.waitForIdle()
        rule.onRoot().performRotaryScrollInput { rotateToScrollVertically(90f) }
        rule.onNodeWithText("Done").performClick()
        assertEquals(3, ((logged!!.load ?: 0.0) / 2.5).toInt())
    }
}
