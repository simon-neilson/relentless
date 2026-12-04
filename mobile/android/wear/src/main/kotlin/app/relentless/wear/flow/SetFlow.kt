package app.relentless.wear.flow

import app.relentless.wear.link.Exercise
import app.relentless.wear.link.Place

/**
 * How the session moves between sets and exercises (FR-TRN-08): the watch's copy of the phone's
 * SetFlow (mobile/lib/features/train/set_flow.dart), for when the phone is away (FR-WATCH-09).
 * Both are tested against the cases in mobile/test/fixtures/set_flow/moving_on.json.
 *
 * - After a set, the next set left in the exercise, counting on from the one just done; then the
 *   next exercise with a set left, counting on from this one and round to the start.
 * - In a superset (exercises linked with "superset with next"), the exercises take turns.
 * - Previous and Next step through every set, done or not, crossing into the exercise before or
 *   after.
 */
object SetFlow {
    /** The first set still to do in [e]. */
    fun firstPending(e: Exercise): Int? = e.sets.firstOrNull { !it.done }?.setNo

    /** The next set still to do in [e] after set [setNo], else the first. */
    fun pendingAfter(e: Exercise, setNo: Int): Int? =
        e.sets.firstOrNull { !it.done && it.setNo > setNo }?.setNo ?: firstPending(e)

    /** The first and last index of the superset [index] is in; itself alone when it isn't. */
    fun superset(exercises: List<Exercise>, index: Int): Pair<Int, Int> {
        var start = index
        while (start > 0 && exercises[start - 1].supersetWithNext) start--
        var end = index
        while (end < exercises.size - 1 && exercises[end].supersetWithNext) end++
        return start to end
    }

    /** Where to go once set [setNo] of exercise [index] is logged, or null when all are done. */
    fun afterLogging(exercises: List<Exercise>, index: Int, setNo: Int): Place? {
        if (exercises.isEmpty()) return null
        val (start, end) = superset(exercises, index)
        val size = end - start + 1
        // In a superset, the next exercise in it with a set left, in turn.
        for (k in 1 until size) {
            val i = start + (index - start + k) % size
            firstPending(exercises[i])?.let { return Place(i, it) }
        }
        pendingAfter(exercises[index], setNo)?.let { return Place(index, it) }
        return pendingFrom(exercises, end + 1)
    }

    /** The first set left in exercise [from] or any after it, round to the start. */
    fun pendingFrom(exercises: List<Exercise>, from: Int): Place? {
        val count = exercises.size
        for (k in 0 until count) {
            val i = (from + k) % count
            firstPending(exercises[i])?.let { return Place(i, it) }
        }
        return null
    }

    /**
     * One set on ([by] 1) or back ([by] -1) from set [setNo] of exercise [index], across
     * exercises; null at either end. With no set open ([setNo] null), back opens the exercise's
     * last set and on goes to the next exercise.
     */
    fun step(exercises: List<Exercise>, index: Int, setNo: Int?, by: Int): Place? {
        if (exercises.isEmpty()) return null
        val count = exercises[index].sets.size
        val from = setNo ?: if (by > 0) count else count + 1
        val next = from + by
        if (next in 1..count) return Place(index, next)
        if (by > 0) {
            for (i in index + 1 until exercises.size) {
                if (exercises[i].sets.isNotEmpty()) return Place(i, firstPending(exercises[i]) ?: 1)
            }
        } else {
            for (i in index - 1 downTo 0) {
                val sets = exercises[i].sets
                if (sets.isNotEmpty()) return Place(i, sets.size)
            }
        }
        return null
    }
}
