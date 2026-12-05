package app.relentless.wear.session

import app.relentless.wear.link.Ack
import app.relentless.wear.link.Exercise
import app.relentless.wear.link.LastSet
import app.relentless.wear.link.Op
import app.relentless.wear.link.Place
import app.relentless.wear.link.Session
import app.relentless.wear.link.SessionItem
import app.relentless.wear.link.SetRow
import app.relentless.wear.link.StartItem
import app.relentless.wear.link.StartList
import app.relentless.wear.link.Suggestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The watch carries on with the phone away, and loses nothing (FR-WATCH-09). Made-up figures. */
class WatchControllerTest {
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

    private val t0 = 1_800_000_000_000L
    private val sent = mutableListOf<Op>()

    private fun set(n: Int, done: Boolean = false) = SetRow(
        setNo = n,
        done = done,
        restSeconds = 120,
        suggestion = Suggestion(amount = 60.0, load = 60.0, reps = 8),
        last = LastSet(enteredAmount = 57.5, reps = 8),
    )

    private val session = Session(
        id = "w-1",
        exercises = listOf(
            Exercise(id = "entry-a", name = "Press", weightUnit = "KG", restSeconds = 120, sets = listOf(set(1), set(2), set(3))),
            Exercise(id = "entry-b", name = "Row", weightUnit = "LB", restSeconds = 90, sets = listOf(set(1), set(2))),
        ),
        at = Place(0, 1),
    )

    private fun log(id: String, entry: String = "entry-a", setNo: Int = 1, amount: Double = 60.0) = Op.Log(
        id = id, entryId = entry, setNo = setNo, setId = "s-$id", enteredAmount = amount, reps = 8,
        at = java.time.Instant.ofEpochMilli(t0).toString(),
    )

    private fun controller(store: MemoryStore = MemoryStore()) =
        WatchController(store, { sent += it }, now = { t0 + 1000 }).also { it.onSession(SessionItem(session = session)) }

    @Test
    fun doneLogsTheSetStartsItsRestAndMovesOn() {
        val c = controller()
        c.act(log("op-1"))
        val view = c.state.value.view
        assertTrue(view.session!!.exercises[0].sets[0].done)
        assertEquals(Place(0, 2), view.at)
        assertEquals(120, view.rest!!.seconds)
        assertEquals(t0 + 120_000, view.rest!!.endsAt)
        assertEquals(480.0, view.session!!.exercises[0].volume)
        assertEquals(listOf("op-1"), sent.map { it.id })
        assertEquals(1, c.state.value.waiting)
    }

    @Test
    fun whatThePhoneHasntSeenStaysOnTopOfItsSession() {
        val store = MemoryStore()
        val c = controller(store)
        c.act(log("op-1"))
        c.act(log("op-2", setNo = 2))
        // The phone sends a session that has only the first.
        val first = session.copy(
            exercises = session.exercises.mapIndexed { i, e ->
                if (i == 0) e.copy(sets = e.sets.map { if (it.setNo == 1) it.copy(done = true, id = "s-op-1") else it }) else e
            },
        )
        c.onSession(SessionItem(session = first, applied = listOf("op-1")))
        assertEquals(listOf("op-2"), store.ops.map { it.id })
        val sets = c.state.value.view.session!!.exercises[0].sets
        assertEquals(listOf(true, true, false), sets.map { it.done })
        assertEquals(Place(0, 3), c.state.value.view.at)
    }

    @Test
    fun nothingIsLostWhenTheWatchRestarts() {
        val store = MemoryStore()
        controller(store).act(log("op-1"))
        // A new controller from the same store: the set is still logged and still waiting.
        val again = WatchController(store, { sent += it }, now = { t0 + 1000 })
        assertTrue(again.state.value.view.session!!.exercises[0].sets[0].done)
        again.resend()
        assertEquals(listOf("op-1", "op-1"), sent.map { it.id })
        again.onAck(Ack(id = "op-1"))
        assertEquals(0, again.state.value.waiting)
    }

    @Test
    fun howHardASetWasIsKeptWithItOnceLogged() {
        val c = controller()
        // Not logged yet: nothing to rate.
        c.act(Op.Effort(id = "op-0", entryId = "entry-a", setNo = 1, rpe = 8.0))
        assertEquals(null, c.state.value.view.session!!.exercises[0].sets[0].rpe)
        c.act(log("op-1"))
        c.act(Op.Effort(id = "op-2", entryId = "entry-a", setNo = 1, rpe = 8.5))
        assertEquals(8.5, c.state.value.view.session!!.exercises[0].sets[0].rpe)
        // The rest it started runs on.
        assertEquals(120, c.state.value.view.rest!!.seconds)
    }

    @Test
    fun aTimedSetAimsForItsExercisesTargetUntilItHasALastTime() {
        val plank = Exercise(id = "entry-p", records = listOf("TIME"), targetSeconds = 45, sets = listOf(SetRow(setNo = 1)))
        assertEquals(45, Targets.of(plank, plank.sets[0], app.relentless.wear.flow.SetPlans()).seconds)
        val again = SetRow(setNo = 1, last = LastSet(durationSeconds = 50))
        assertEquals(50, Targets.of(plank, again, app.relentless.wear.flow.SetPlans()).seconds)
    }

    @Test
    fun aSetLoggedOnThePhoneFirstStands() {
        val c = controller()
        val phoneFirst = session.copy(
            exercises = session.exercises.mapIndexed { i, e ->
                if (i == 0) e.copy(sets = e.sets.map { if (it.setNo == 1) it.copy(done = true, id = "phone", reps = 10) else it }) else e
            },
        )
        c.onSession(SessionItem(session = phoneFirst))
        c.act(log("op-1"))
        assertEquals(10, c.state.value.view.session!!.exercises[0].sets[0].reps)
    }

    @Test
    fun aChangeAheadCarriesForwardAndDoAgainCopiesTheSet() {
        val c = controller()
        c.act(Op.Save(id = "op-1", entryId = "entry-a", setNo = 2, load = 62.5))
        val e = c.state.value.view.session!!.exercises[0]
        val plans = c.state.value.view.plans
        assertEquals(60.0, Targets.of(e, e.sets[0], plans).load)
        assertEquals(62.5, Targets.of(e, e.sets[1], plans).load)
        assertEquals(62.5, Targets.of(e, e.sets[2], plans).load)

        c.act(Op.AddSet(id = "op-2", entryId = "entry-a", again = true))
        val after = c.state.value.view
        assertEquals(Place(0, 4), after.at)
        assertEquals(62.5, Targets.of(after.session!!.exercises[0], after.session!!.exercises[0].sets[3], after.plans).load)
    }

    @Test
    fun aChangedRestIsKeptAndCarriesOn() {
        val c = controller()
        c.act(log("op-1"))
        c.act(Op.Rest(id = "op-2", entryId = "entry-a", setNo = 1, restSeconds = 150))
        val view = c.state.value.view
        assertEquals(150, view.rest!!.seconds)
        assertEquals(listOf(150, 150, 150), view.session!!.exercises[0].sets.map { it.restSeconds })
        c.act(Op.Skip(id = "op-3", entryId = "entry-a", setNo = 1, takenSeconds = 40))
        assertNull(c.state.value.view.rest)
        // Skipping early keeps the length set.
        assertEquals(listOf(150, 150, 150), c.state.value.view.session!!.exercises[0].sets.map { it.restSeconds })
    }

    @Test
    fun aSetWithItsRestTickOffGoesStraightOnAndTheSetsAfterFollow() {
        val c = controller()
        c.act(log("op-1").copy(restSeconds = 150, restOff = true))
        val view = c.state.value.view
        // No rest, and the length is kept for when it's back on (FR-TRN-10).
        assertNull(view.rest)
        assertEquals(Place(0, 2), view.at)
        val sets = view.session!!.exercises[0].sets
        assertEquals(listOf(true, true, true), sets.map { it.restOff })
        assertEquals(listOf(120, 120, 120), sets.map { it.restSeconds })
    }

    @Test
    fun aWeightInPoundsCountsInKilos() {
        val c = controller()
        c.act(log("op-1", entry = "entry-b", amount = 100.0))
        assertEquals(45.359237, c.state.value.view.session!!.exercises[1].sets[0].loadCounted!!, 1e-9)
    }

    private val startList = StartList(next = StartItem(ref = "tpl-1", name = "Upper", weekNo = 2, exercises = 2, sets = 5))

    @Test
    fun aSessionStartedOnTheWatchShowsAsStartingUntilThePhonesArrives() {
        val c = WatchController(MemoryStore(), { sent += it }, now = { t0 }).also { it.onSession(SessionItem(start = startList)) }
        assertEquals(startList, c.state.value.start)
        c.act(Op.Start(id = "op-1", workoutId = "w-1", from = "next", ref = "tpl-1", weekNo = 2))
        assertTrue(c.state.value.view.starting)
        assertNull(c.state.value.view.session)
        c.onSession(SessionItem(session = session, applied = listOf("op-1")))
        assertFalse(c.state.value.view.starting)
        assertEquals("w-1", c.state.value.view.session!!.id)
        assertEquals(0, c.state.value.waiting)
    }

    @Test
    fun aLoggedSetFixedOnTheWatchShowsItsNewFigures() {
        val c = controller()
        c.act(log("op-1"))
        c.act(Op.Fix(id = "op-2", entryId = "entry-a", setNo = 1, enteredAmount = 62.5, reps = 6))
        val row = c.state.value.view.session!!.exercises[0].sets[0]
        assertTrue(row.done)
        assertEquals(62.5, row.enteredAmount!!, 1e-9)
        assertEquals(6, row.reps)
        // A set not logged yet isn't changed by a fix.
        c.act(Op.Fix(id = "op-3", entryId = "entry-a", setNo = 3, reps = 2))
        assertNull(c.state.value.view.session!!.exercises[0].sets[2].reps)
    }

    @Test
    fun aDiscardedSessionGoesFromTheWatchWithNoSummary() {
        val c = controller()
        c.act(log("op-1"))
        c.act(Op.Discard(id = "op-2", workoutId = "w-1"))
        val view = c.state.value.view
        assertNull(view.session)
        assertNull(view.rest)
        assertFalse(view.finished)
        assertEquals("op-2", sent.last().id)
    }

    @Test
    fun aStartTheWatchGaveUpOnIsNotAskedForAgain() {
        val c = WatchController(MemoryStore(), { sent += it }, now = { t0 }).also { it.onSession(SessionItem(start = startList)) }
        c.act(Op.Start(id = "op-1", workoutId = "w-1", from = "quick"))
        assertTrue(c.state.value.view.starting)
        c.cancelStart()
        assertFalse(c.state.value.view.starting)
        assertEquals(0, c.state.value.waiting)
        sent.clear()
        c.resend()
        assertTrue(sent.isEmpty())
        // The phone had started it already: its session still shows.
        c.onSession(SessionItem(session = session, applied = listOf("op-1")))
        assertEquals("w-1", c.state.value.view.session!!.id)
    }

    @Test
    fun aStartThePhoneTurnsDownSaysSo() {
        val c = WatchController(MemoryStore(), { sent += it }, now = { t0 }).also { it.onSession(SessionItem(start = startList)) }
        c.act(Op.Start(id = "op-1", workoutId = "w-1", from = "quick"))
        c.onAck(Ack(id = "op-1", ok = false, problem = "running"))
        assertTrue(c.state.value.startFailed)
        assertFalse(c.state.value.view.starting)
        // Asking again clears it.
        c.act(Op.Start(id = "op-2", workoutId = "w-2", from = "quick"))
        assertFalse(c.state.value.startFailed)
    }

    @Test
    fun aFinishedSessionStaysShownUntilItsClosed() {
        val c = controller()
        c.act(Op.Finish(id = "op-1", workoutId = "w-1", at = java.time.Instant.ofEpochMilli(t0).toString()))
        // The phone has it, and nothing runs now.
        c.onSession(SessionItem(applied = listOf("op-1"), start = startList))
        assertTrue(c.state.value.view.finished)
        assertEquals("w-1", c.state.value.view.session!!.id)
        c.closeFinished()
        assertNull(c.state.value.view.session)
        assertEquals(startList, c.state.value.start)
    }

    @Test
    fun theNeedToUpdateComesFromThePhoneAndAnythingElseIsPassedOver() {
        val store = MemoryStore()
        val watch = WatchController(store, { sent += it }, now = { t0 })
        watch.onSession(SessionItem(update = UPDATE_WATCH))
        assertEquals(UPDATE_WATCH, watch.state.value.update)

        watch.onSession(SessionItem(update = UPDATE_PHONE))
        assertEquals(UPDATE_PHONE, watch.state.value.update)

        watch.onSession(SessionItem(update = "something-new"))
        assertNull(watch.state.value.update)

        watch.onSession(SessionItem())
        assertNull(watch.state.value.update)
    }
}
