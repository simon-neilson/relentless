package app.relentless.wear.ui

import android.view.ViewConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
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
 * Changing a set's figures on the watch (FR-WATCH-04): a click of the bezel is one step, a rep or
 * the weight step, and the number pad shows the figure as it is and closes without changing it.
 * Made-up figures.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w227dp-h227dp-small-notlong-round-watch-xhdpi-keyshidden-nonav")
class SetScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val exercise = Exercise(id = "entry-a", name = "Press", weightUnit = "KG", sets = listOf(SetRow(setNo = 1)))
    private var logged: Figures? = null
    private var click = 0f

    private val swiped = mutableListOf<Int>()

    private fun show(set: SetRow = exercise.sets[0], target: Figures = Figures(load = 60.0, reps = 8)) = rule.setContent {
        click = ViewConfiguration.get(LocalContext.current).scaledVerticalScrollFactor
        RelentlessTheme {
            AppScaffold {
                SetScreen(exercise, set, target, chip = null, onDone = { logged = it }, onSwipe = { swiped += it })
            }
        }
    }

    @Test
    fun swipingUpOpensTheNextSetAndDownThePrevious() {
        show()
        // Across the middle of the screen, over the figures.
        rule.onRoot().performTouchInput { swipeUp(startY = centerY + 70f, endY = centerY - 70f) }
        rule.onRoot().performTouchInput { swipeDown(startY = centerY - 70f, endY = centerY + 70f) }
        assertEquals(listOf(1, -1), swiped)
    }

    @Test
    fun aLoggedSetChangedSaysSave() {
        show(SetRow(setNo = 1, done = true, enteredAmount = 60.0, reps = 8), Figures(load = 60.0, reps = 8))
        rule.onNodeWithText("Logged").assertExists()
        turn(1)
        rule.onNodeWithText("Save").performClick()
        assertEquals(9, logged!!.reps)
    }

    private fun turn(clicks: Int) = repeat(kotlin.math.abs(clicks)) {
        rule.onRoot().performRotaryScrollInput {
            // Clicks of a bezel come apart in time.
            advanceEventTime(200)
            rotateToScrollVertically(if (clicks > 0) click else -click)
        }
    }

    @Test
    fun eachClickOfTheBezelIsOneStep() {
        show()
        // Reps are ringed first: each click is one rep.
        turn(-3)
        // A tap rings the weight: each click is the weight step.
        rule.onNodeWithText("60").performClick()
        turn(2)
        rule.onNodeWithText("Done").performClick()
        assertEquals(65.0, logged!!.load!!, 1e-9)
        assertEquals(5, logged!!.reps)
    }

    @Test
    fun theRestPillTurnsTheRestOffAndTheBezelLeavesItBe() {
        show()
        rule.onNodeWithText("Rest").performClick()
        rule.onNodeWithText("No rest").assertExists()
        turn(1)
        rule.onNodeWithText("No rest").assertExists()
        rule.onNodeWithText("Done").performClick()
        assertEquals(true, logged!!.restOff)
        assertEquals(9, logged!!.reps)
    }

    @Test
    fun tappingTheRingedFigureOpensThePadWithTheFigureAsItIs() {
        show()
        // The first tap rings the weight, the second opens its pad.
        rule.onNodeWithText("60").performClick()
        rule.onNodeWithText("60").performClick()
        rule.onNodeWithText("Now 60 kg").assertExists()
        rule.onNodeWithText("7").performClick()
        rule.onNodeWithText("2").performClick()
        rule.onNodeWithText("OK").performClick()
        rule.onNodeWithText("Done").performClick()
        assertEquals(72.0, logged!!.load!!, 1e-9)
        assertEquals(8, logged!!.reps)
    }

    @Test
    fun theCrossClosesThePadLeavingTheFigure() {
        show()
        rule.onNodeWithText("60").performClick()
        rule.onNodeWithText("60").performClick()
        rule.onNodeWithText("9").performClick()
        rule.onNodeWithText("✕").performClick()
        rule.onNodeWithText("Done").performClick()
        assertEquals(60.0, logged!!.load!!, 1e-9)
    }

    /**
     * In the app the set shares a pager with the exercises list: the bezel turns the set's figure,
     * not the list on the page out of view.
     */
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
        rule.setContent {
            click = ViewConfiguration.get(LocalContext.current).scaledVerticalScrollFactor
            WatchApp(WatchState(WatchView(session, Place(0, 1))), phoneNear = true, actions = actions)
        }
        rule.waitForIdle()
        turn(3)
        rule.onNodeWithText("Done").performClick()
        assertEquals(3, logged!!.reps)
    }
}
