package app.relentless.wear.session

import app.relentless.wear.flow.PlannedSet
import app.relentless.wear.flow.Rests
import app.relentless.wear.flow.SetFlow
import app.relentless.wear.flow.SetPlans
import app.relentless.wear.link.Exercise
import app.relentless.wear.link.Op
import app.relentless.wear.link.Place
import app.relentless.wear.link.Session
import app.relentless.wear.link.SetRow

/** A rest running after set [setNo] of entry [entryId], ending at [endsAt] (ms since 1970). */
data class RestRun(val entryId: String, val setNo: Int, val seconds: Int, val startedAt: Long) {
    val endsAt: Long get() = startedAt + seconds * 1000L
}

/** The session as the watch shows it: the phone's, with what the watch did since on top. */
data class WatchView(
    val session: Session?,
    val at: Place?,
    val plans: SetPlans = SetPlans(),
    val rest: RestRun? = null,
    val finished: Boolean = false,
    /** A session asked for from the watch, until the phone's arrives (FR-WATCH-02). */
    val starting: Boolean = false,
)

/**
 * Applies the watch's own operations to the session at once, so the watch moves on with the phone
 * away (FR-WATCH-09), by the same rules as the phone: moving on (SetFlow), the rest cascade
 * (Rests), changes carried forward (SetPlans). The phone's answer replaces it when it comes.
 */
object SessionEngine {
    /** The phone's [session] with [pending] operations on top, in order. */
    fun rebuild(session: Session?, pending: List<Op>, rest: RestRun?): WatchView {
        var view = WatchView(session = session, at = session?.let { it.at ?: SetFlow.pendingFrom(it.exercises, 0) }, rest = rest)
        for (op in pending) view = apply(view, op)
        return view
    }

    fun apply(view: WatchView, op: Op): WatchView {
        if (op is Op.Start) return if (view.session == null) view.copy(starting = true) else view
        val session = view.session ?: return view
        if (op is Op.Finish) return view.copy(finished = true, rest = null)
        // Discarded: nothing runs any more, and nothing of it is shown.
        if (op is Op.Discard) return WatchView(session = null, at = null)
        val entryId = when (op) {
            is Op.Log -> op.entryId
            is Op.Save -> op.entryId
            is Op.Fix -> op.entryId
            is Op.Rest -> op.entryId
            is Op.Skip -> op.entryId
            is Op.GoTo -> op.entryId
            is Op.AddSet -> op.entryId
            is Op.Effort -> op.entryId
            else -> return view
        }
        val index = session.exercises.indexOfFirst { it.id == entryId }
        if (index < 0) return view
        val exercise = session.exercises[index]
        return when (op) {
            is Op.GoTo -> view.copy(at = Place(index, op.setNo))
            is Op.Fix -> view.copy(
                session = session.withExercise(
                    index,
                    withSet(exercise, op.setNo) { row ->
                        if (!row.done) {
                            row
                        } else {
                            row.copy(
                                enteredAmount = op.enteredAmount ?: row.enteredAmount,
                                reps = op.reps ?: row.reps,
                                durationSeconds = op.durationSeconds ?: row.durationSeconds,
                                distanceMeters = op.distanceMeters ?: row.distanceMeters,
                                count = op.count ?: row.count,
                                value = op.value ?: row.value,
                            )
                        }
                    },
                ),
            )
            is Op.Save -> view.copy(
                plans = view.plans.change(
                    entryId,
                    op.setNo,
                    PlannedSet(op.load, op.reps, op.meters, op.count, op.value, op.restSeconds),
                ),
            )
            is Op.Log -> log(view, session, index, exercise, op)
            is Op.Effort -> view.copy(
                session = session.withExercise(index, withSet(exercise, op.setNo) { if (it.done) it.copy(rpe = op.rpe) else it }),
            )
            is Op.Rest -> {
                val updated = withSet(exercise, op.setNo) { it.copy(restSeconds = op.restSeconds) }
                val rest = view.rest?.takeIf { it.entryId == entryId && it.setNo == op.setNo }
                view.copy(
                    session = session.withExercise(index, Rests.cascade(updated)),
                    rest = rest?.copy(seconds = op.restSeconds) ?: view.rest,
                )
            }
            // Skipping ends the rest and leaves its length as set (FR-TRN-10).
            is Op.Skip -> view.copy(rest = null)
            is Op.AddSet -> {
                val last = exercise.sets.lastOrNull()
                val setNo = exercise.sets.size + 1
                val added = Rests.cascade(exercise.copy(sets = exercise.sets + SetRow(setNo = setNo, kind = last?.kind)))
                var plans = view.plans
                if (op.again && last != null) {
                    val f = Targets.of(exercise, last, view.plans)
                    plans = plans.change(entryId, setNo, PlannedSet(f.load, f.reps, f.meters, f.count, f.value))
                }
                view.copy(session = session.withExercise(index, added), at = Place(index, setNo), plans = plans)
            }
            else -> view
        }
    }

    private fun log(view: WatchView, session: Session, index: Int, exercise: Exercise, op: Op.Log): WatchView {
        val row = exercise.sets.firstOrNull { it.setNo == op.setNo } ?: return view
        // Logged on the phone first: the phone's stands (FR-WATCH-09).
        if (row.done) return view
        // The Rest tick off keeps the length for later and records none (FR-TRN-10).
        val rest = (if (op.restOff) null else op.restSeconds) ?: row.restSeconds ?: exercise.restSeconds ?: Rests.DEFAULT_SECONDS
        val counted = counted(exercise, row, op.enteredAmount)
        val counts = op.kind != "WARMUP" && counted != null && op.reps != null
        val logged = row.copy(
            id = row.id ?: op.setId,
            done = true,
            kind = op.kind,
            enteredAmount = op.enteredAmount,
            loadCounted = counted,
            reps = op.reps,
            durationSeconds = op.durationSeconds,
            distanceMeters = op.distanceMeters,
            count = op.count,
            value = op.value,
            rpe = op.rpe,
            restSeconds = rest,
            restOff = op.restOff,
        )
        val volume = (exercise.volume ?: 0.0) + if (counts) counted!! * op.reps!! else 0.0
        val updated = Rests.cascade(
            exercise.copy(sets = exercise.sets.map { if (it.setNo == op.setNo) logged else it }, volume = volume),
        )
        val next = session.withExercise(index, updated)
        return view.copy(
            session = next,
            plans = view.plans.without(exercise.id, op.setNo),
            at = SetFlow.afterLogging(next.exercises, index, op.setNo),
            rest = if (op.restOff) null else RestRun(exercise.id, op.setNo, rest, parseMillis(op.at)),
        )
    }

    /**
     * The weight counted for a set typed as [amount] in the exercise's unit: the phone's own
     * figure when it's the target's weight, else converted. The phone works it out again, with its
     * weight rules, once it's back (FR-WATCH-09).
     */
    private fun counted(exercise: Exercise, row: SetRow, amount: Double?): Double? {
        amount ?: return null
        row.suggestion?.let { if (it.amount == amount && it.load != null) return it.load }
        return if (exercise.weightUnit == "LB") amount * KG_PER_LB else amount
    }

    private const val KG_PER_LB = 0.45359237

    private fun withSet(exercise: Exercise, setNo: Int, change: (SetRow) -> SetRow) =
        exercise.copy(sets = exercise.sets.map { if (it.setNo == setNo) change(it) else it })

    private fun Session.withExercise(index: Int, exercise: Exercise) =
        copy(exercises = exercises.mapIndexed { i, e -> if (i == index) exercise else e })

    private fun parseMillis(at: String): Long =
        runCatching { java.time.Instant.parse(at).toEpochMilli() }.getOrDefault(System.currentTimeMillis())
}
