package app.relentless.wear.session

import androidx.compose.runtime.mutableStateOf
import app.relentless.wear.health.WorkoutRecorder
import app.relentless.wear.link.Op
import app.relentless.wear.ui.EffortAsk
import app.relentless.wear.ui.EffortScale
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * What each tap on a running session does (SPEC §4.27): the operation it sends the phone through
 * [controller], and what the [recorder] measures around it (FR-WATCH-08). Split from MainActivity
 * (code review of 5 Dec 2026), so it runs in a test with a fake recorder and clock.
 *
 * @param buzz vibrates in a pattern, as the settings ask
 */
class SessionActions(
    private val controller: WatchController,
    private val recorder: WorkoutRecorder,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val buzz: (LongArray) -> Unit = {},
) {
    /** How hard the last set was, asked over the rest after it (FR-WATCH-06), or null. */
    val effortAsk = mutableStateOf<EffortAsk?>(null)

    /** The session's average heart rate, once it's finished and was recorded. */
    val sessionHeart = mutableStateOf<Int?>(null)

    fun done(exercise: Int, setNo: Int, figures: Figures) {
        val e = controller.session?.exercises?.getOrNull(exercise) ?: return
        val set = e.sets.firstOrNull { it.setNo == setNo } ?: return
        val plans = controller.state.value.view.plans
        if (set.done) {
            // A set already logged, changed: saved as it is now (FR-TRN-08), with no rest.
            if (figures.copy(rest = null) == Targets.of(e, set, plans).copy(rest = null)) return
            controller.act(
                Op.Fix(
                    id = newId(),
                    entryId = e.id,
                    setNo = setNo,
                    enteredAmount = figures.load,
                    reps = figures.reps,
                    durationSeconds = figures.seconds,
                    distanceMeters = figures.meters,
                    count = figures.count,
                    value = figures.value,
                ),
            )
            return
        }
        val rest = figures.rest ?: Targets.of(e, set, plans).rest
        val at = now()
        val heart = recorder.setDone(at)
        controller.act(
            Op.Log(
                id = newId(),
                entryId = e.id,
                setNo = setNo,
                setId = set.id ?: newId(),
                kind = set.kind ?: "WORKING",
                enteredAmount = figures.load,
                reps = figures.reps,
                durationSeconds = figures.seconds,
                distanceMeters = figures.meters,
                count = figures.count,
                value = figures.value,
                restSeconds = if (figures.restOff) null else rest,
                restOff = figures.restOff,
                at = Instant.ofEpochMilli(at).toString(),
                heartRateAvg = heart?.avg,
                heartRateMax = heart?.max,
            ),
        )
        // How hard it was, over the rest after it, when asked for (FR-WATCH-06).
        val session = controller.session
        val state = controller.state.value
        effortAsk.value = if (state.settings.askEffort && state.view.rest != null && session != null) {
            EffortAsk(e.id, setNo, EffortScale.of(session.effortScale))
        } else {
            null
        }
    }

    fun changeRest(by: Int) {
        val rest = controller.state.value.view.rest ?: return
        val seconds = (rest.seconds + by).coerceIn(0, MAX_REST)
        controller.act(Op.Rest(id = newId(), entryId = rest.entryId, setNo = rest.setNo, restSeconds = seconds))
    }

    fun skipRest() {
        val rest = controller.state.value.view.rest ?: return
        val at = now()
        val taken = ((at - rest.startedAt) / 1000).toInt().coerceAtLeast(0)
        recorder.setBegins(at)
        effortAsk.value = null
        controller.act(Op.Skip(id = newId(), entryId = rest.entryId, setNo = rest.setNo, takenSeconds = taken))
    }

    fun restEnded() {
        val settings = controller.state.value.settings
        if (settings.buzzOnWatch) buzz(settings.restPattern.toLongArray())
        controller.state.value.view.rest?.let { recorder.setBegins(it.endsAt) }
        effortAsk.value = null
        controller.endRest()
    }

    fun effort(entryId: String, setNo: Int, rpe: Double) {
        effortAsk.value = null
        controller.act(Op.Effort(id = newId(), entryId = entryId, setNo = setNo, rpe = rpe))
    }

    fun closeEffort() {
        effortAsk.value = null
    }

    fun timerEnded() {
        buzz(controller.state.value.settings.restPattern.toLongArray())
    }

    fun goTo(exercise: Int, setNo: Int) {
        val e = controller.session?.exercises?.getOrNull(exercise) ?: return
        controller.act(Op.GoTo(id = newId(), entryId = e.id, setNo = setNo))
    }

    fun open(exercise: Int) {
        val e = controller.session?.exercises?.getOrNull(exercise) ?: return
        val setNo = e.sets.firstOrNull { !it.done }?.setNo ?: e.sets.lastOrNull()?.setNo ?: return
        controller.act(Op.GoTo(id = newId(), entryId = e.id, setNo = setNo))
    }

    fun addSet(exercise: Int, again: Boolean) {
        val e = controller.session?.exercises?.getOrNull(exercise) ?: return
        controller.act(Op.AddSet(id = newId(), entryId = e.id, again = again))
    }

    fun discard() {
        val session = controller.session ?: return
        effortAsk.value = null
        sessionHeart.value = null
        controller.act(Op.Discard(id = newId(), workoutId = session.id))
    }

    fun finish() {
        val session = controller.session ?: return
        val at = Instant.ofEpochMilli(now()).toString()
        scope.launch {
            // What the watch measured goes with the finish: the phone compares its burn with the
            // other devices', never adding them (FR-WATCH-08).
            val worn = recorder.finish()
            sessionHeart.value = worn?.heart?.avg
            controller.act(
                Op.Finish(
                    id = newId(),
                    workoutId = session.id,
                    at = at,
                    kcal = worn?.kcal,
                    heartRateAvg = worn?.heart?.avg,
                    heartRateMax = worn?.heart?.max,
                ),
            )
        }
    }

    private companion object {
        const val MAX_REST = 900
    }
}
