package app.relentless.wear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.hierarchicalFocusGroup
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import app.relentless.wear.R
import app.relentless.wear.link.Place
import app.relentless.wear.session.Figures
import app.relentless.wear.session.Targets
import app.relentless.wear.session.UPDATE_PHONE
import app.relentless.wear.session.WatchState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the screens can ask for; each becomes one operation (SPEC §8.9). */
interface WatchActions {
    fun done(exercise: Int, setNo: Int, figures: Figures)
    fun changeRest(by: Int)
    fun skipRest()
    fun restEnded()
    fun open(exercise: Int)
    fun addSet(exercise: Int, again: Boolean)
    fun finish()

    /** The answer to "Keep your other workout?" (FR-WATCH-08): true keeps it, and sets go without heart rate. */
    fun keepOtherWorkout(keep: Boolean) {}

    /** How hard the set just logged was, as RPE (FR-WATCH-06). */
    fun effort(entryId: String, setNo: Int, rpe: Double) {}

    /** The effort picker closed untouched. */
    fun closeEffort() {}

    /** A timed set's timer reached its time (FR-WATCH-03). */
    fun timerEnded() {}

    /** Asks the phone to start a session (FR-WATCH-02). */
    fun start(choice: StartChoice) {}

    /** The finished session's summary was closed. */
    fun closeFinished() {}

    /** Opens set [setNo] of exercise [exercise]: a swipe up or down on the set (FR-WATCH-03). */
    fun goTo(exercise: Int, setNo: Int) {}

    /** Discards the running session, once the person has said yes to the question. */
    fun discard() {}

    /** The person stopped waiting for the phone to start a session. */
    fun cancelStart() {}

    /** The person read why the watch asks for its permissions, before a session starts. */
    fun permissionsExplained() {}
}

/** The set to ask "How hard was it?" about, over the rest after it (FR-WATCH-06). */
data class EffortAsk(val entryId: String, val setNo: Int, val scale: EffortScale)

/**
 * The heart rate the screens show (FR-WATCH-08): the live reading while a session is recorded, the
 * session's average once it's finished, and whether to ask about another app's workout.
 */
data class HeartShown(val live: Int? = null, val sessionAvg: Int? = null, val askKeepOther: Boolean = false)

/**
 * The watch app (SPEC §4.27): nothing running says to start on the phone; a set or its rest, with
 * the session's exercises a swipe to the left; and a finished session's line.
 */
@Composable
fun WatchApp(
    state: WatchState,
    phoneNear: Boolean,
    actions: WatchActions,
    clock: () -> Long = System::currentTimeMillis,
    heart: HeartShown = HeartShown(),
    effort: EffortAsk? = null,
    chooseOpen: Boolean = false,
    explainPermissions: Boolean = false,
) {
    RelentlessTheme {
        AppScaffold {
            val view = state.view
            val session = view.session
            KeepOtherWorkout(heart.askKeepOther, actions::keepOtherWorkout)
            when {
                view.finished -> Message(
                    stringResource(R.string.finished),
                    listOfNotNull(
                        stringResource(R.string.finished_body, session?.exercises?.sumOf { e -> e.sets.count { it.done } } ?: 0),
                        heart.sessionAvg?.let { stringResource(R.string.finished_heart, it) },
                    ).joinToString("\n"),
                    button = stringResource(R.string.close),
                    onButton = actions::closeFinished,
                )
                explainPermissions -> Message(
                    stringResource(R.string.before_start_title),
                    stringResource(R.string.before_start_body),
                    button = stringResource(R.string.continue_label),
                    onButton = actions::permissionsExplained,
                )
                view.starting -> Starting(actions::cancelStart)
                // Too old to start anything until updated; a running session carries on (FR-UPD-06).
                session == null && state.update != null -> Message(
                    stringResource(if (state.update == UPDATE_PHONE) R.string.update_phone_title else R.string.update_watch_title),
                    stringResource(if (state.update == UPDATE_PHONE) R.string.update_phone_body else R.string.update_watch_body),
                )
                session == null && state.start != null -> StartScreen(
                    start = state.start,
                    phoneNear = phoneNear,
                    failed = state.startFailed,
                    onStart = actions::start,
                    chooseOpen = chooseOpen,
                )
                session == null -> Message(stringResource(R.string.waiting_title), stringResource(R.string.waiting_body))
                else -> {
                    // A quiet chip while sets wait for the phone (FR-WATCH-09), never as an error.
                    val chip = if (state.waiting > 0 && !phoneNear) stringResource(R.string.phone_away, state.waiting) else null
                    val pager = rememberPagerState { 2 }
                    val scope = rememberCoroutineScope()
                    // The set a rest just ran out before, shown as "Rest over" for a moment (FR-WATCH-05).
                    var restOver by remember { mutableStateOf<Place?>(null) }
                    LaunchedEffect(view.at) { if (restOver != view.at) restOver = null }
                    HorizontalPager(state = pager) { page ->
                        // Only the page in view takes the bezel or crown: the other page's list would
                        // otherwise scroll unseen, ticking, while the set's figures stay put.
                        Box(Modifier.fillMaxSize().hierarchicalFocusGroup(active = page == pager.currentPage)) {
                            if (page == 1) {
                                ExercisesScreen(
                                    session = session,
                                    current = view.at?.exercise ?: 0,
                                    onOpen = { actions.open(it); scope.launch { pager.animateScrollToPage(0) } },
                                    onAddSet = { again ->
                                        actions.addSet(view.at?.exercise ?: 0, again)
                                        scope.launch { pager.animateScrollToPage(0) }
                                    },
                                    onFinish = actions::finish,
                                    onDiscard = actions::discard,
                                )
                            } else {
                                val rest = view.rest
                                if (rest != null) {
                                    var now by remember { mutableLongStateOf(clock()) }
                                    LaunchedEffect(rest) {
                                        while (true) {
                                            now = clock()
                                            if (now >= rest.endsAt) {
                                                restOver = view.at
                                                actions.restEnded()
                                                break
                                            }
                                            delay(250)
                                        }
                                    }
                                    val next = view.at?.let { at ->
                                        session.exercises.getOrNull(at.exercise)?.let { e ->
                                            stringResource(R.string.up_next_set, e.name, at.setNo)
                                        }
                                    }
                                    Box(Modifier.fillMaxSize()) {
                                    RestScreen(
                                        secondsLeft = ((rest.endsAt - now + 999) / 1000).toInt(),
                                        total = rest.seconds,
                                        upNext = next,
                                        chip = chip,
                                        onChange = actions::changeRest,
                                        onSkip = actions::skipRest,
                                        heartRate = heart.live,
                                    )
                                    effort?.let { ask ->
                                        EffortPicker(
                                            scale = ask.scale,
                                            onPick = { actions.effort(ask.entryId, ask.setNo, it) },
                                            onClose = actions::closeEffort,
                                        )
                                    }
                                    }
                                } else {
                                    val at = view.at
                                    val exercise = at?.let { session.exercises.getOrNull(it.exercise) }
                                    val set = exercise?.sets?.firstOrNull { it.setNo == at.setNo }
                                    if (exercise == null || set == null) {
                                        Message(stringResource(R.string.all_done), "")
                                    } else if (restOver == at) {
                                        RestOver(exercise, set, Targets.of(exercise, set, view.plans), onDone = { restOver = null })
                                    } else {
                                        SetScreen(
                                            exercise = exercise,
                                            set = set,
                                            target = Targets.of(exercise, set, view.plans),
                                            chip = chip,
                                            onDone = { figures -> actions.done(at.exercise, set.setNo, figures) },
                                            heartRate = heart.live,
                                            onTimerEnd = actions::timerEnded,
                                            clock = clock,
                                            onSwipe = { by ->
                                                val i = exercise.sets.indexOfFirst { it.setNo == set.setNo }
                                                exercise.sets.getOrNull(i + by)?.let { actions.goTo(at.exercise, it.setNo) }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** How long Starting… shows before the watch says what it waits for. */
const val STARTING_SLOW_MILLIS = 10_000L

/**
 * Starting… while the phone starts the session (FR-WATCH-02). The phone only hears the watch while
 * Relentless is open on it, so after a while it says so, with Cancel, rather than spin forever.
 */
@Composable
private fun Starting(onCancel: () -> Unit) {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(STARTING_SLOW_MILLIS)
        slow = true
    }
    StartingScreen(slow, onCancel)
}

@Composable
internal fun StartingScreen(slow: Boolean, onCancel: () -> Unit) {
    if (slow) {
        Message(
            stringResource(R.string.starting_slow_title),
            stringResource(R.string.starting_slow_body),
            button = stringResource(R.string.cancel),
            onButton = onCancel,
        )
    } else {
        Message(stringResource(R.string.starting), "")
    }
}

@Composable
private fun Message(title: String, body: String, button: String? = null, onButton: () -> Unit = {}) {
    ScreenScaffold {
        Box(Modifier.fillMaxSize()) {
            Column(
                // Clear of the button at the bottom edge, when there is one.
                modifier = Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, bottom = if (button != null) 40.dp else 0.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                if (body.isNotEmpty()) {
                    Text(
                        body,
                        modifier = Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (button != null) {
                EdgeButton(
                    onClick = onButton,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    buttonSize = EdgeButtonSize.Small,
                ) { Text(button) }
            }
        }
    }
}

/** The live heart rate, quietly, above a set or a rest (FR-WATCH-08); nothing without a reading. */
@Composable
fun HeartRateLine(heartRate: Int?) {
    heartRate ?: return
    Text(
        stringResource(R.string.heart_rate, heartRate),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.tertiary,
    )
}

/**
 * Another app is recording a workout (FR-WATCH-08). Keeping it is the default: the tick, or
 * swiping the question away, keeps it; the cross records the session here instead, which ends it.
 */
@Composable
private fun KeepOtherWorkout(visible: Boolean, answer: (Boolean) -> Unit) {
    AlertDialog(
        visible = visible,
        onDismissRequest = { answer(true) },
        title = { Text(stringResource(R.string.keep_other_title), textAlign = TextAlign.Center) },
        text = { Text(stringResource(R.string.keep_other_body), textAlign = TextAlign.Center) },
        confirmButton = { AlertDialogDefaults.ConfirmButton(onClick = { answer(true) }) },
        dismissButton = { AlertDialogDefaults.DismissButton(onClick = { answer(false) }) },
    )
}
