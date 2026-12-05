package app.relentless.wear.health

import kotlin.math.roundToInt

/** An average and a highest heart rate, in beats a minute. */
data class Heart(val avg: Int, val max: Int)

/**
 * The heart rate the watch read through a session, a reading about every second (FR-WATCH-08), so
 * each set can have its own: from the end of the rest before it to Done. Readings outside what a
 * heart does are passed over.
 */
class HeartRates {
    private val times = ArrayList<Long>()
    private val beats = ArrayList<Int>()

    /** A reading of [bpm] at [at], in epoch milliseconds. Readings may come in batches, out of order. */
    fun add(at: Long, bpm: Double) {
        if (bpm.isNaN() || bpm < MIN || bpm > MAX) return
        val rounded = bpm.roundToInt()
        // Most come in order, so most go at the end.
        var i = times.size
        while (i > 0 && times[i - 1] > at) i--
        if (i > 0 && times[i - 1] == at) {
            beats[i - 1] = rounded
            return
        }
        times.add(i, at)
        beats.add(i, rounded)
    }

    /** The latest reading, if any. */
    val latest: Int? get() = beats.lastOrNull()

    /** The readings from [from] (or the first, when null) to [to], both included; null with none. */
    fun over(from: Long?, to: Long): Heart? {
        var sum = 0L
        var n = 0
        var max = 0
        for (i in times.indices) {
            val t = times[i]
            if (t > to) break
            if (from != null && t < from) continue
            sum += beats[i]
            n++
            if (beats[i] > max) max = beats[i]
        }
        return if (n == 0) null else Heart((sum.toDouble() / n).roundToInt(), max)
    }

    /** Every reading of the session; null with none. */
    fun session(): Heart? = over(null, Long.MAX_VALUE)

    fun clear() {
        times.clear()
        beats.clear()
    }

    private companion object {
        // What the server keeps (FR-WATCH-08): a reading outside it is a sensor's slip.
        const val MIN = 20.0
        const val MAX = 250.0
    }
}
