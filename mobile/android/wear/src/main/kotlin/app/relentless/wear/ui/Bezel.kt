package app.relentless.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlin.math.sign

/**
 * Turns of the bezel or crown, as clicks (FR-WATCH-04). A crown sends many small scrolls, about
 * [PIXELS_PER_CLICK] to a click. A low-resolution bezel, such as a Galaxy Watch's touch or turning
 * bezel, sends one event a click, of whatever size the watch gives it, so each event is a click.
 */
class BezelClicks(private val lowRes: Boolean) {
    private var turned = 0f

    /** The clicks in a scroll of [pixels]; the rest is kept for the next. */
    fun of(pixels: Float): Int {
        if (lowRes) return pixels.sign.toInt()
        turned += pixels
        val clicks = (turned / PIXELS_PER_CLICK).toInt()
        turned -= clicks * PIXELS_PER_CLICK
        return clicks
    }

    companion object {
        const val PIXELS_PER_CLICK = 30f

        /** What a watch with a low-resolution bezel says it has, as Wear's own lists read it. */
        const val LOW_RES_FEATURE = "android.hardware.rotaryencoder.lowres"
    }
}

/** Clicks for this watch's bezel or crown. */
@Composable
fun rememberBezelClicks(): BezelClicks {
    val context = LocalContext.current
    return remember { BezelClicks(context.packageManager.hasSystemFeature(BezelClicks.LOW_RES_FEATURE)) }
}
