package app.relentless.wear.ui

import android.view.ViewConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Turns of the bezel or crown, as clicks (FR-WATCH-04): one click, the tick felt on the wrist,
 * moves a figure exactly one step: a rep, or the exercise's weight step, never more.
 *
 * Android reports a click as one unit of scroll, which reaches the app as the watch's scroll factor
 * in pixels ([pixelsPerClick]), and a watch may split it into several events. So the scroll adds
 * up and each whole unit is one click; and once a click has counted, whatever else arrives in the
 * same burst ([burstMillis]) the same way belongs to it.
 */
class BezelClicks(private val pixelsPerClick: Float, private val burstMillis: Long = BURST_MILLIS) {
    private var turned = 0f
    private var clickedAt = Long.MIN_VALUE / 2
    private var clickedUp = true

    /** The clicks in a scroll of [pixels] at [at] (ms); the rest is kept for the next. */
    fun of(pixels: Float, at: Long): Int {
        if (pixels == 0f) return 0
        val up = pixels > 0
        if (up == clickedUp && at - clickedAt < burstMillis) return 0
        // Turning back starts afresh, so a click the other way is never swallowed.
        if (turned != 0f && (turned > 0) != up) turned = 0f
        turned += pixels
        val units = turned / pixelsPerClick
        // A hair under a whole click still counts, against rounding; never more than one an event.
        val clicks = (units + if (up) SLACK else -SLACK).toInt().coerceIn(-1, 1)
        if (clicks == 0) return 0
        turned = 0f
        clickedAt = at
        clickedUp = up
        return clicks
    }

    companion object {
        private const val SLACK = 0.02f

        /** Events this soon after a click, the same way, are part of it. */
        const val BURST_MILLIS = 40L

        /** When the watch gives no scroll factor. */
        const val FALLBACK_PIXELS = 64f
    }
}

/** Clicks for this watch's bezel or crown. */
@Composable
fun rememberBezelClicks(): BezelClicks {
    val context = LocalContext.current
    return remember {
        val factor = ViewConfiguration.get(context).scaledVerticalScrollFactor
        BezelClicks(if (factor > 0f) factor else BezelClicks.FALLBACK_PIXELS)
    }
}
