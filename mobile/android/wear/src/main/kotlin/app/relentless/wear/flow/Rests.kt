package app.relentless.wear.flow

import app.relentless.wear.link.Exercise

/**
 * Each set's rest (FR-TRN-27), as the phone and the server work it out: the rest logged with a
 * done set, else the rest after the set before it. Set 1 takes the exercise's planned rest. The
 * watch's copy of OverviewMath.cascadeRests, tested against
 * mobile/test/fixtures/set_flow/rests.json.
 */
object Rests {
    /** A set's rest when its exercise plans none. */
    const val DEFAULT_SECONDS = 90

    /**
     * [exercise] with each set still to do resting as the set before it, its Rest tick too
     * (FR-TRN-10): set 1 takes the exercise's [Exercise.restAfter].
     */
    fun cascade(exercise: Exercise): Exercise {
        var rest = exercise.restSeconds ?: DEFAULT_SECONDS
        var off = !exercise.restAfter
        val sets = exercise.sets.map { s ->
            var row = s
            if (s.done && s.restSeconds != null) {
                rest = s.restSeconds
            } else {
                row = row.copy(restSeconds = rest)
            }
            if (s.done) off = s.restOff else row = row.copy(restOff = off)
            row
        }
        return exercise.copy(sets = sets)
    }
}
