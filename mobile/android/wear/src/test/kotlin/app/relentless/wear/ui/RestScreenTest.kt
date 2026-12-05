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
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.wear.compose.material3.AppScaffold
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The rest shows its whole length beside the time left, and the bezel changes both (FR-WATCH-05). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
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
}
