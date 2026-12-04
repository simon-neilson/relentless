package app.relentless.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import app.relentless.wear.R
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlinx.coroutines.delay

/** How effort is given (FR-TRN-12): RPE, or reps in reserve. One measure either way, kept as RPE. */
enum class EffortScale(val choices: List<Double>, val start: Double) {
    RPE(listOf(6.0, 6.5, 7.0, 7.5, 8.0, 8.5, 9.0, 9.5, 10.0), 8.0),
    RIR(listOf(5.0, 4.0, 3.0, 2.0, 1.0, 0.0), 2.0),
    ;

    /** The RPE kept for [value] on this scale: RIR 2 is RPE 8. */
    fun toRpe(value: Double) = if (this == RIR) 10 - value else value

    companion object {
        fun of(name: String) = if (name == "rir") RIR else RPE
    }
}

/**
 * How hard the set just logged was (FR-WATCH-06): over the rest, for 6 seconds. The bezel moves
 * through the scale, a tap saves, and left alone it closes by itself, so it never holds up a set.
 */
@Composable
fun EffortPicker(scale: EffortScale, onPick: (Double) -> Unit, onClose: () -> Unit) {
    var index by remember(scale) { mutableIntStateOf(scale.choices.indexOf(scale.start).coerceAtLeast(0)) }
    var touchedAt by remember { mutableIntStateOf(0) }
    var turned by remember { mutableFloatStateOf(0f) }
    val focus = remember { FocusRequester() }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // Each turn of the bezel gives it another 6 seconds.
    LaunchedEffect(touchedAt) {
        delay(OPEN_MILLIS)
        onClose()
    }
    val value = scale.choices[index]
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .onRotaryScrollEvent { event ->
                turned += event.verticalScrollPixels
                val clicks = (turned / 30f).toInt()
                if (clicks != 0) {
                    turned -= clicks * 30f
                    index = (index + clicks).coerceIn(0, scale.choices.lastIndex)
                    touchedAt++
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                }
                true
            }
            .focusRequester(focus)
            .focusable()
            .clickable { onPick(scale.toRpe(value)) },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        ) {
            Text(
                stringResource(R.string.effort_question),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Text(
                FORMAT.format(value),
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                stringResource(if (scale == EffortScale.RIR) R.string.effort_rir else R.string.effort_rpe),
                style = MaterialTheme.typography.labelSmall,
            )
            Text(
                stringResource(R.string.effort_tap),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

private const val OPEN_MILLIS = 6_000L
private val FORMAT = DecimalFormat("0.#", DecimalFormatSymbols(Locale.ROOT))
