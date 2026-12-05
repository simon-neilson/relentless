package app.relentless.wear.flow

import app.relentless.wear.link.Exercise
import kotlinx.serialization.Serializable

/** One set still to do, as changed by hand ahead of doing it: each figure null where left alone. */
@Serializable
data class PlannedSet(
    val load: Double? = null,
    val reps: Int? = null,
    val meters: Double? = null,
    val count: Int? = null,
    val value: Double? = null,
    /** The rest after it, in seconds. */
    val rest: Int? = null,
) {
    val hasFigures: Boolean
        get() = load != null || reps != null || meters != null || count != null || value != null

    /** Each figure of this, or else of [other]. */
    fun orElse(other: PlannedSet) = PlannedSet(
        load = load ?: other.load,
        reps = reps ?: other.reps,
        meters = meters ?: other.meters,
        count = count ?: other.count,
        value = value ?: other.value,
        rest = rest ?: other.rest,
    )
}

/**
 * The sets still to do that were changed by hand, by exercise entry and set number (FR-TRN-08):
 * the watch's copy of the phone's SetPlans (mobile/lib/features/train/set_plans.dart), tested
 * against mobile/test/fixtures/set_flow/carry_forward.json.
 *
 * A change carries forward: a set left alone takes each figure from the nearest set before it that
 * was changed, until a set already done. A change carries only to sets of its kind, so a warm-up's
 * never reaches a working set.
 */
data class SetPlans(val byEntry: Map<String, Map<Int, PlannedSet>> = emptyMap()) {
    /** Set [setNo] of entry [entryId] as changed by hand, if it was. */
    fun own(entryId: String, setNo: Int): PlannedSet? = byEntry[entryId]?.get(setNo)

    /** With set [setNo] of entry [entryId] changed: each figure given replaces its own. */
    fun change(entryId: String, setNo: Int, plan: PlannedSet): SetPlans {
        val was = own(entryId, setNo)
        val now = if (was == null) plan else plan.orElse(was)
        return SetPlans(byEntry + (entryId to (byEntry[entryId].orEmpty() + (setNo to now))))
    }

    /** Without set [setNo] of entry [entryId]: it was done. */
    fun without(entryId: String, setNo: Int): SetPlans {
        val sets = byEntry[entryId] ?: return this
        if (setNo !in sets) return this
        val rest = sets - setNo
        return SetPlans(if (rest.isEmpty()) byEntry - entryId else byEntry + (entryId to rest))
    }

    /** What set [setNo] is planned at, own or carried forward; null when nothing is, or it's done. */
    fun effective(exercise: Exercise, setNo: Int): PlannedSet? {
        val sets = byEntry[exercise.id] ?: return null
        val done = exercise.sets.filter { it.done }.map { it.setNo }.toSet()
        if (setNo in done) return null
        val warm = exercise.sets.associate { it.setNo to it.warmUp }
        fun warmUp(n: Int) = warm[n] ?: false
        var found = PlannedSet()
        var n = setNo
        while (n >= 1 && (n == setNo || (n !in done && warmUp(n) == warmUp(setNo)))) {
            sets[n]?.let { found = found.orElse(it) }
            n--
        }
        return if (found.hasFigures || found.rest != null) found else null
    }
}
