package app.relentless.wear.session

import app.relentless.wear.health.Heart
import app.relentless.wear.health.WorkoutRecorder
import app.relentless.wear.health.Worn
import app.relentless.wear.link.Exercise
import app.relentless.wear.link.Op
import app.relentless.wear.link.Place
import app.relentless.wear.link.Session
import app.relentless.wear.link.SessionItem
import app.relentless.wear.link.SetRow
import app.relentless.wear.link.Suggestion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What each tap on a running session sends, and what the watch measures around it (FR-WATCH-08). Made-up figures. */
class SessionActionsTest {
    private class MemoryStore : WatchStore {
        var ops: List<Op> = emptyList()
        var item: SessionItem? = null
        var restRun: RestRun? = null
        override fun pending() = ops
        override fun setPending(ops: List<Op>) { this.ops = ops }
        override fun session() = item
        override fun setSession(item: SessionItem) { this.item = item }
        override fun rest() = restRun
        override fun setRest(rest: RestRun?) { restRun = rest }
    }

    /** A recorder that remembers what it was told and gives back set figures. */
    private class FakeRecorder(var heart: Heart? = null, var worn: Worn? = null) : WorkoutRecorder {
        val begins = mutableListOf<Long>()
        val done = mutableListOf<Long>()
        var finished = 0
        override val heartRate: StateFlow<Int?> = MutableStateFlow(null)
        override val active = false
        override fun handles(sessionId: String) = false
        override suspend fun otherWorkout() = false
        override fun skip(sessionId: String) {}
        override suspend fun start(sessionId: String, lifting: Boolean) {}
        override fun setBegins(at: Long) { begins += at }
        override fun setDone(at: Long): Heart? { done += at; return heart }
        override suspend fun finish(): Worn? { finished++; return worn }
        override suspend fun stop() {}
    }

    private val t0 = 1_800_000_000_000L
    private var clock = t0
    private var ids = 0
    private val sent = mutableListOf<Op>()

    private val session = Session(
        id = "w-1",
        exercises = listOf(
            Exercise(
                id = "entry-a",
                name = "Press",
                weightUnit = "KG",
                restSeconds = 120,
                sets = listOf(1, 2).map {
                    SetRow(setNo = it, restSeconds = 120, suggestion = Suggestion(amount = 60.0, load = 60.0, reps = 8))
                },
            ),
        ),
        at = Place(0, 1),
    )

    private fun actions(recorder: FakeRecorder): Pair<SessionActions, WatchController> {
        val controller = WatchController(MemoryStore(), { sent += it }, now = { clock })
        controller.onSession(SessionItem(session = session))
        // Unconfined: a launched finish runs to its end before the call returns.
        val scope = CoroutineScope(Dispatchers.Unconfined)
        return SessionActions(controller, recorder, scope, now = { clock }, newId = { "id-${++ids}" }) to controller
    }

    @Test
    fun aSetDoneCarriesItsHeartRateFromTheRecorder() {
        val recorder = FakeRecorder(heart = Heart(avg = 120, max = 150))
        val (actions, _) = actions(recorder)

        actions.done(0, 1, Figures(load = 60.0, reps = 8))

        val log = sent.single() as Op.Log
        assertEquals(listOf(t0), recorder.done)
        assertEquals(120, log.heartRateAvg)
        assertEquals(150, log.heartRateMax)
        assertEquals(120, log.restSeconds)
        assertEquals(java.time.Instant.ofEpochMilli(t0).toString(), log.at)
    }

    @Test
    fun skippingTheRestStartsTheNextSetNow() {
        val recorder = FakeRecorder()
        val (actions, _) = actions(recorder)
        actions.done(0, 1, Figures(load = 60.0, reps = 8))
        clock = t0 + 45_000

        actions.skipRest()

        val skip = sent.last() as Op.Skip
        assertEquals(45, skip.takenSeconds)
        assertEquals(listOf(t0 + 45_000), recorder.begins)
    }

    @Test
    fun aRestThatEndsStartsTheNextSetWhenItWasDue() {
        val recorder = FakeRecorder()
        val (actions, controller) = actions(recorder)
        actions.done(0, 1, Figures(load = 60.0, reps = 8))
        val endsAt = controller.state.value.view.rest!!.endsAt

        actions.restEnded()

        assertEquals(listOf(endsAt), recorder.begins)
        assertNull(controller.state.value.view.rest)
    }

    @Test
    fun theFinishCarriesWhatTheWatchMeasured() {
        val recorder = FakeRecorder(worn = Worn(kcal = 310, heart = Heart(avg = 118, max = 162)))
        val (actions, _) = actions(recorder)

        actions.finish()

        val finish = sent.last() as Op.Finish
        assertEquals(1, recorder.finished)
        assertEquals(310, finish.kcal)
        assertEquals(118, finish.heartRateAvg)
        assertEquals(162, finish.heartRateMax)
        assertEquals(118, actions.sessionHeart.value)
    }

    @Test
    fun aDoneSetChangedToWhatItAlreadyWasSendsNothing() {
        val (actions, controller) = actions(FakeRecorder())
        actions.done(0, 1, Figures(load = 60.0, reps = 8))
        val logged = sent.size
        val set = controller.session!!.exercises[0].sets.first { it.setNo == 1 }
        val same = Targets.of(controller.session!!.exercises[0], set, controller.state.value.view.plans)

        actions.done(0, 1, same)

        assertEquals(logged, sent.size)
    }
}
