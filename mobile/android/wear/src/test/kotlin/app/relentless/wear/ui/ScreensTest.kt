package app.relentless.wear.ui

import androidx.compose.runtime.Composable
import androidx.wear.compose.material3.AppScaffold
import app.relentless.wear.link.Exercise
import app.relentless.wear.link.LastSet
import app.relentless.wear.link.Place
import app.relentless.wear.link.Session
import app.relentless.wear.link.SetRow
import app.relentless.wear.link.StartItem
import app.relentless.wear.link.StartList
import app.relentless.wear.link.Suggestion
import app.relentless.wear.session.Figures
import app.relentless.wear.session.RestRun
import app.relentless.wear.session.WatchState
import app.relentless.wear.session.WatchView
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The watch's screens on a round Galaxy Watch-sized screen, rendered on the JVM (SPEC §8.9).
 * `./gradlew recordRoborazziDebug` writes them to src/test/screenshots. Made-up figures.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w227dp-h227dp-small-notlong-round-watch-xhdpi-keyshidden-nonav")
class ScreensTest {
    private val t0 = 1_800_000_000_000L

    private fun row(n: Int, done: Boolean = false, kind: String? = null) = SetRow(
        setNo = n,
        done = done,
        kind = kind,
        restSeconds = 120,
        enteredAmount = if (done) 60.0 else null,
        loadCounted = if (done) 60.0 else null,
        reps = if (done) 8 else null,
        suggestion = Suggestion(amount = 62.5, load = 62.5, reps = 8),
        last = LastSet(enteredAmount = 60.0, reps = 8),
    )

    private val session = Session(
        id = "w-1",
        name = "Upper",
        exercises = listOf(
            Exercise(
                id = "entry-a",
                name = "Bench press",
                weightUnit = "KG",
                weightStep = 2.5,
                records = listOf("WEIGHT", "REPS"),
                restSeconds = 120,
                previousVolume = 1900.0,
                volume = 960.0,
                sets = listOf(row(1, true), row(2, true), row(3), row(4)),
            ),
            Exercise(
                id = "entry-b",
                name = "Plank",
                records = listOf("TIME"),
                sets = listOf(SetRow(setNo = 1, last = LastSet(durationSeconds = 60)), SetRow(setNo = 2)),
            ),
        ),
    )

    private val actions = object : WatchActions {
        override fun done(exercise: Int, setNo: Int, figures: Figures) {}
        override fun changeRest(by: Int) {}
        override fun skipRest() {}
        override fun restEnded() {}
        override fun open(exercise: Int) {}
        override fun addSet(exercise: Int, again: Boolean) {}
        override fun finish() {}
    }

    private fun shot(name: String, content: @Composable () -> Unit) =
        captureRoboImage("src/test/screenshots/$name.png") { content() }


    @Test
    fun theSet() = shot("1_set") {
        WatchApp(
            WatchState(WatchView(session, Place(0, 3))),
            phoneNear = true,
            actions = actions,
            clock = { t0 },
            heart = HeartShown(live = 128),
        )
    }

    @Test
    fun theLastSetSaysWhatBeatsLastTime() {
        val last = session.copy(
            exercises = listOf(session.exercises[0].copy(sets = listOf(row(1, true), row(2, true), row(3, true), row(4)), volume = 1440.0)),
        )
        shot("2_last_set") {
            WatchApp(WatchState(WatchView(last, Place(0, 4))), phoneNear = true, actions = actions, clock = { t0 })
        }
    }

    @Test
    fun theRest() = shot("3_rest") {
        WatchApp(
            WatchState(WatchView(session, Place(0, 3), rest = RestRun("entry-a", 2, 120, t0 - 37_000))),
            phoneNear = true,
            actions = actions,
            clock = { t0 },
            heart = HeartShown(live = 104),
        )
    }

    @Test
    fun aTimedSetWithThePhoneAway() = shot("4_timed_phone_away") {
        WatchApp(WatchState(WatchView(session, Place(1, 1)), waiting = 3), phoneNear = false, actions = actions, clock = { t0 })
    }

    @Test
    fun theExercises() = shot("5_exercises") {
        RelentlessTheme {
            AppScaffold {
                ExercisesScreen(session, current = 0, onOpen = {}, onAddSet = {}, onFinish = {})
            }
        }
    }

    @Test
    fun finishedWithItsHeartRate() = shot("7_finished") {
        WatchApp(
            WatchState(WatchView(session, null, finished = true)),
            phoneNear = true,
            actions = actions,
            clock = { t0 },
            heart = HeartShown(sessionAvg = 112),
        )
    }

    @Test
    fun anotherAppsWorkoutIsKeptUnlessToldOtherwise() = shot("8_keep_other_workout") {
        WatchApp(
            WatchState(WatchView(session, Place(0, 3))),
            phoneNear = true,
            actions = actions,
            clock = { t0 },
            heart = HeartShown(askKeepOther = true),
        )
    }

    @Test
    fun aTimedSetCountsDownToItsTime() {
        val plank = session.copy(
            exercises = listOf(session.exercises[1].copy(targetSeconds = 60)),
        )
        val e = plank.exercises[0]
        shot("9_timer_running") {
            RelentlessTheme {
                AppScaffold {
                    SetScreen(
                        exercise = e,
                        set = e.sets[0],
                        target = Figures(seconds = 60),
                        chip = null,
                        onDone = {},
                        clock = { t0 },
                        timerStartedAt = t0 - 23_000,
                    )
                }
            }
        }
    }

    @Test
    fun theNumberPad() = shot("10_number_pad") {
        RelentlessTheme { AppScaffold { NumberPad(Field.WEIGHT, "kg", current = "62.5", onDone = {}, onCancel = {}) } }
    }

    @Test
    fun howHardWasIt() = shot("11_effort") {
        RelentlessTheme { AppScaffold { EffortPicker(EffortScale.RPE, onPick = {}, onClose = {}) } }
    }

    @Test
    fun theBezelCueBesideTheRingedFigure() = shot("12_bezel_cue") {
        WatchApp(WatchState(WatchView(session, Place(0, 3))), phoneNear = true, actions = actions, clock = { t0 })
    }

    @Test
    fun startingSaysWhatItWaitsFor() = shot("16_starting_slow") {
        RelentlessTheme { AppScaffold { StartingScreen(slow = true, onCancel = {}) } }
    }

    @Test
    fun thePermissionsAreExplainedBeforeTheFirstStart() = shot("17_before_start") {
        WatchApp(
            WatchState(WatchView(null, null), start = startList),
            phoneNear = true,
            actions = actions,
            clock = { t0 },
            explainPermissions = true,
        )
    }

    @Test
    fun discardingAsksFirst() = shot("18_discard") {
        RelentlessTheme {
            AppScaffold {
                ExercisesScreen(session, current = 0, onOpen = {}, onAddSet = {}, onFinish = {}, confirmingDiscard = true)
            }
        }
    }

    @Test
    fun nothingRunning() = shot("6_waiting") {
        WatchApp(WatchState(WatchView(null, null)), phoneNear = true, actions = actions, clock = { t0 })
    }

    private val startList = StartList(
        next = StartItem(ref = "tpl-1", name = "Upper", weekNo = 3, exercises = 5, sets = 18, volumeToBeat = 6240.0),
        sessions = listOf(StartItem(ref = "tpl-1", name = "Upper"), StartItem(ref = "tpl-2", name = "Lower")),
        types = listOf(StartItem(ref = "type-1", name = "Mobility")),
        quickName = "Quick workout",
    )

    @Test
    fun startingFromTheWatch() = shot("13_start") {
        WatchApp(WatchState(WatchView(null, null), start = startList), phoneNear = true, actions = actions, clock = { t0 })
    }

    @Test
    fun choosingAnotherSession() = shot("14_choose_another") {
        WatchApp(WatchState(WatchView(null, null), start = startList), phoneNear = true, actions = actions, clock = { t0 }, chooseOpen = true)
    }

    @Test
    fun startingNeedsThePhone() = shot("15_start_phone_away") {
        WatchApp(WatchState(WatchView(null, null), start = startList), phoneNear = false, actions = actions, clock = { t0 })
    }
}
