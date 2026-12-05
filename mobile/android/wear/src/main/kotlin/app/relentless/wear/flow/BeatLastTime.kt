package app.relentless.wear.flow

import app.relentless.wear.link.Exercise
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.math.sign

/**
 * What the last set of an exercise needs to beat last time (FR-TRN-30): the watch's copy of the
 * phone's BeatLastTime (mobile/lib/features/train/beat_last_time.dart), tested against
 * mobile/test/fixtures/set_flow/beat_last_time.json.
 *
 * Beating last time means today's volume on the exercise ends above its previousVolume. The figure
 * is the fewest whole reps at the counted weight that does that, given the sets already done.
 */
sealed interface BeatLastTime {
    /** [reps] at the current weight takes the exercise past [previous]. */
    data class With(val reps: Int, val previous: Double) : BeatLastTime

    /** Today's sets have already passed [previous]. */
    data class Already(val previous: Double) : BeatLastTime

    companion object {
        /**
         * The fewest reps for set [setNo] to beat last time, worked out in hundredths, so
         * 4 × 68.2 against a gap of 272.8 needs 5. Null when there's nothing to say: no last time,
         * it isn't the only set left, it's a warm-up, or its counted weight isn't known.
         */
        fun forSet(exercise: Exercise, setNo: Int, counted: Double?, kind: String): BeatLastTime? {
            val previous = exercise.previousVolume ?: return null
            if (previous <= 0) return null
            val set = exercise.sets.firstOrNull { it.setNo == setNo } ?: return null
            if (set.done || kind == "WARMUP") return null
            if (exercise.sets.any { it.setNo != setNo && !it.done }) return null
            val today = exercise.volume ?: 0.0
            val gap = hundredths(previous - today)
            if (gap < 0) return Already(previous)
            if (counted == null || counted <= 0) return null
            val perRep = hundredths(counted)
            if (perRep <= 0) return null
            return With((gap / perRep + 1).toInt(), previous)
        }

        /** In hundredths, halves away from zero, as Dart rounds. */
        private fun hundredths(x: Double): Long = (abs(x) * 100).roundToLong() * x.sign.toLong()
    }
}
