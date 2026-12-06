package app.relentless.wear.ui

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The splash plays briefly as the app opens, and a tap ends it at once (NFR-UX-07). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w227dp-h227dp-small-notlong-round-watch-xhdpi-keyshidden-nonav")
class SplashTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun itPlaysThenHandsOver() {
        var done = 0
        rule.mainClock.autoAdvance = false
        rule.setContent { Splash { done++ } }
        rule.mainClock.advanceTimeBy(600)
        rule.onRoot().captureRoboImage("src/test/screenshots/20_splash.png")
        assertEquals(0, done)
        rule.mainClock.advanceTimeBy(SPLASH_MILLIS)
        assertEquals(1, done)
    }

    @Test
    fun aTapEndsIt() {
        var done = 0
        rule.setContent { Splash { done++ } }
        rule.onNodeWithContentDescription("Relentless").performClick()
        assertEquals(1, done)
    }
}
