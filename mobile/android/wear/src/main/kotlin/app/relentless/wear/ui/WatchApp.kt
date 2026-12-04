package app.relentless.wear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import app.relentless.wear.R
import app.relentless.wear.session.Figures
import app.relentless.wear.session.Targets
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
}

/**
 * The watch app (SPEC §4.27): nothing running says to start on the phone; a set or its rest, with
 * the session's exercises a swipe to the left; and a finished session's line.
 */
@Composable
fun WatchApp(state: WatchState, phoneNear: Boolean, actions: WatchActions, clock: () -> Long = System::currentTimeMillis) {
    RelentlessTheme {
        AppScaffold {
            val view = state.view
            val session = view.session
            when {
                view.finished -> Message(
                    stringResource(R.string.finished),
                    stringResource(R.string.finished_body, session?.exercises?.sumOf { e -> e.sets.count { it.done } } ?: 0),
                )
                session == null -> Message(stringResource(R.string.waiting_title), stringResource(R.string.waiting_body))
                else -> {
                    // A quiet chip while sets wait for the phone (FR-WATCH-09), never as an error.
                    val chip = if (state.waiting > 0 && !phoneNear) stringResource(R.string.phone_away, state.waiting) else null
                    val pager = rememberPagerState { 2 }
                    val scope = rememberCoroutineScope()
                    HorizontalPager(state = pager) { page ->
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
                            )
                            return@HorizontalPager
                        }
                        val rest = view.rest
                        if (rest != null) {
                            var now by remember { mutableLongStateOf(clock()) }
                            LaunchedEffect(rest) {
                                while (true) {
                                    now = clock()
                                    if (now >= rest.endsAt) {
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
                            RestScreen(
                                secondsLeft = ((rest.endsAt - now + 999) / 1000).toInt(),
                                total = rest.seconds,
                                upNext = next,
                                chip = chip,
                                onChange = actions::changeRest,
                                onSkip = actions::skipRest,
                            )
                        } else {
                            val at = view.at
                            val exercise = at?.let { session.exercises.getOrNull(it.exercise) }
                            val set = exercise?.sets?.firstOrNull { it.setNo == at.setNo }
                            if (exercise == null || set == null) {
                                Message(stringResource(R.string.all_done), "")
                            } else {
                                SetScreen(
                                    exercise = exercise,
                                    set = set,
                                    target = Targets.of(exercise, set, view.plans),
                                    chip = chip,
                                    onDone = { figures -> actions.done(at.exercise, set.setNo, figures) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Message(title: String, body: String) {
    ScreenScaffold {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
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
    }
}
