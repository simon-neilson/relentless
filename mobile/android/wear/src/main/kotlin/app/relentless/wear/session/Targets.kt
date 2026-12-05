package app.relentless.wear.session

import app.relentless.wear.flow.SetPlans
import app.relentless.wear.link.Exercise
import app.relentless.wear.link.SetRow

/** What a set shows (FR-WATCH-03): the figures its exercise records, and whether each is a target. */
data class Figures(
    val load: Double? = null,
    val reps: Int? = null,
    val seconds: Int? = null,
    val meters: Double? = null,
    val count: Int? = null,
    val value: Double? = null,
    val rest: Int? = null,
    /** The Rest tick off (FR-TRN-10). */
    val restOff: Boolean = false,
)

/**
 * A set's figures: what was logged, once it's done; else its target, from a change made ahead
 * of it (FR-TRN-08), the phone's suggestion (FR-TRN-09), or last time's same set.
 */
object Targets {
    fun of(exercise: Exercise, set: SetRow, plans: SetPlans): Figures {
        if (set.done) {
            return Figures(
                load = set.enteredAmount,
                reps = set.reps,
                seconds = set.durationSeconds,
                meters = set.distanceMeters,
                count = set.count,
                value = set.value,
                rest = set.restSeconds,
                restOff = set.restOff,
            )
        }
        val plan = plans.effective(exercise, set.setNo)
        val last = set.last
        val suggestion = set.suggestion
        return Figures(
            load = plan?.load ?: suggestion?.amount ?: last?.enteredAmount,
            reps = plan?.reps ?: suggestion?.reps ?: last?.reps,
            seconds = last?.durationSeconds ?: exercise.targetSeconds,
            meters = plan?.meters ?: last?.distanceMeters,
            count = plan?.count ?: last?.count,
            value = plan?.value ?: last?.value,
            rest = plan?.rest ?: set.restSeconds,
            restOff = set.restOff,
        )
    }
}
