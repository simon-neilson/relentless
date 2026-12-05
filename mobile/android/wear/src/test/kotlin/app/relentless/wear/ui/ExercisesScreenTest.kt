package app.relentless.wear.ui

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.wear.compose.material3.AppScaffold
import app.relentless.wear.link.Exercise
import app.relentless.wear.link.Session
import app.relentless.wear.link.SetRow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Discarding a session on the watch always asks first (FR-WATCH-07). Made-up figures. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w227dp-h227dp-small-notlong-round-watch-xhdpi-keyshidden-nonav")
class ExercisesScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun discardSessionAsksBeforeAnythingGoes() {
        var discarded = 0
        val session = Session(
            id = "w-1",
            exercises = listOf(Exercise(id = "e", name = "Press", sets = listOf(SetRow(setNo = 1, done = true), SetRow(setNo = 2)))),
        )
        rule.setContent {
            RelentlessTheme {
                AppScaffold {
                    ExercisesScreen(session, current = 0, onOpen = {}, onAddSet = {}, onFinish = {}, onDiscard = { discarded++ })
                }
            }
        }
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Discard session"))
        rule.onNodeWithText("Discard session").performClick()
        rule.onNodeWithText("Discard this session?").assertExists()
        rule.onNodeWithText("Its 1 logged set is deleted, on your phone too. This can't be undone.").assertExists()
        assertEquals(0, discarded)
    }
}
