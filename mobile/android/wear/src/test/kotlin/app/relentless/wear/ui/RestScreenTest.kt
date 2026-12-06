package app.relentless.wear.ui

import android.view.ViewConfiguration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performRotaryScrollInput
import app.relentless.wear.link.Exercise
import app.relentless.wear.link.SetRow
import app.relentless.wear.session.Figures
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import androidx.wear.compose.material3.AppScaffold
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The rest shows its whole length beside the time left, and the bezel changes both; when it runs
 * out, "Rest over" names the next set and opens it (FR-WATCH-05). Made-up figures.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w227dp-h227dp-small-notlong-round-watch-xhdpi-keyshidden-nonav")
class RestScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private var click = 0f

    @Test
    fun theWholeRestShowsAndFollowsTheBezel() {
        rule.setContent {
            click = ViewConfiguration.get(LocalContext.current).scaledVerticalScrollFactor
            var total by remember { mutableIntStateOf(120) }
            RelentlessTheme {
                AppScaffold {
                    RestScreen(secondsLeft = total - 37, total = total, upNext = null, chip = null, onChange = { total += it }, onSkip = {})
                }
            }
        }
        rule.onNodeWithText("1:23").assertExists()
        rule.onNodeWithText("of 2:00").assertExists()

        rule.onRoot().performRotaryScrollInput {
            advanceEventTime(200)
            rotateToScrollVertically(click)
        }

        rule.onNodeWithText("1:38").assertExists()
        rule.onNodeWithText("of 2:15").assertExists()
    }

    private val press = Exercise(id = "entry-a", name = "Press", weightUnit = "KG", sets = listOf(SetRow(setNo = 1, done = true), SetRow(setNo = 2), SetRow(setNo = 3)))

    private fun restOver(onDone: () -> Unit) = rule.setContent {
        RelentlessTheme { RestOver(press, press.sets[1], Figures(load = 62.5, reps = 8), onDone) }
    }

    @Test
    fun restOverNamesTheNextSetAndOpensIt() {
        var opened = 0
        rule.mainClock.autoAdvance = false
        restOver { opened++ }
        rule.mainClock.advanceTimeBy(900)
        rule.onRoot().captureRoboImage("src/test/screenshots/19_rest_over.png")
        rule.onNodeWithText("62.5 × 8").assertExists()
        rule.onNodeWithText("Press · set 2 of 3").assertExists()
        rule.onNodeWithText("REST OVER").assertExists()
        assertEquals(0, opened)
        rule.mainClock.advanceTimeBy(REST_OVER_MILLIS)
        assertEquals(1, opened)
    }

    @Test
    fun aTapOpensTheSetAtOnce() {
        var opened = 0
        restOver { opened++ }
        rule.onNodeWithText("62.5 × 8").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun theNextSetShowsUnderTheRestAndStaysUsable() {
        var total = 120
        var skipped = 0
        var figures: Figures? = null
        rule.setContent {
            click = ViewConfiguration.get(LocalContext.current).scaledVerticalScrollFactor
            var shown by remember { mutableIntStateOf(total) }
            val rest = RestShown(secondsLeft = shown - 37, total = shown, onChange = { total += it; shown = total }, onSkip = { skipped++ })
            RelentlessTheme {
                AppScaffold {
                    SetScreen(press, press.sets[1], Figures(load = 62.5, reps = 8), chip = null, onDone = {}, rest = rest, onFigures = { figures = it })
                }
            }
        }
        rule.onNodeWithText("1:23").assertExists()
        rule.onNodeWithText("62.5").assertExists()

        // The rest is ringed first: the bezel moves it.
        rule.onRoot().performRotaryScrollInput {
            advanceEventTime(200)
            rotateToScrollVertically(click)
        }
        rule.onNodeWithText("of 2:15").assertExists()

        // A tap rings the reps instead, and the bezel moves them, not the rest.
        rule.onNodeWithText("8").performClick()
        rule.onRoot().performRotaryScrollInput {
            advanceEventTime(200)
            rotateToScrollVertically(click)
        }
        rule.waitForIdle()
        assertEquals(9, figures?.reps)
        rule.onNodeWithText("of 2:15").assertExists()

        rule.onNodeWithText("Skip recovery").performClick()
        assertEquals(1, skipped)
    }
}
