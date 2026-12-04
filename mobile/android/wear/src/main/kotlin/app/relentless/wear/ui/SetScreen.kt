package app.relentless.wear.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import app.relentless.wear.R
import app.relentless.wear.flow.BeatLastTime
import app.relentless.wear.link.Exercise
import app.relentless.wear.link.SetRow
import app.relentless.wear.session.Figures
import kotlin.math.abs

/** A figure a set records (FR-TRN-40), and how far one click of the bezel moves it. */
enum class Field { WEIGHT, REPS, TIME, DISTANCE, COUNT, NUMBER }

/** The fields [exercise] records, in order; a tick alone records none. */
fun fieldsOf(exercise: Exercise): List<Field> {
    val records = exercise.records.ifEmpty { listOf("WEIGHT", "REPS") }
    return records.mapNotNull { r -> Field.entries.firstOrNull { it.name == r } }
}

/** [figures] with [field] moved [clicks] steps of the bezel (FR-WATCH-04). */
fun step(figures: Figures, field: Field, clicks: Int, exercise: Exercise): Figures {
    val weightStep = exercise.weightStep ?: if (exercise.weightUnit == "LB") 5.0 else 2.5
    return when (field) {
        Field.WEIGHT -> figures.copy(load = ((figures.load ?: 0.0) + clicks * weightStep).coerceAtLeast(0.0))
        Field.REPS -> figures.copy(reps = ((figures.reps ?: 0) + clicks).coerceAtLeast(0))
        Field.TIME -> figures.copy(seconds = ((figures.seconds ?: 0) + clicks * 5).coerceAtLeast(0))
        Field.DISTANCE -> figures.copy(meters = ((figures.meters ?: 0.0) + clicks * 100).coerceAtLeast(0.0))
        Field.COUNT -> figures.copy(count = ((figures.count ?: 0) + clicks).coerceAtLeast(0))
        Field.NUMBER -> figures.copy(value = ((figures.value ?: 0.0) + clicks).coerceAtLeast(0.0))
    }
}

/**
 * One set (FR-WATCH-03): the exercise, which set of how many, last time's same set, and its figures
 * large, in the target colour with "target" until touched. The bezel or crown moves the ringed
 * figure, a tap rings another, and Done at the bottom edge logs it as shown.
 */
@Composable
fun SetScreen(
    exercise: Exercise,
    set: SetRow,
    target: Figures,
    chip: String?,
    onDone: (Figures) -> Unit,
    heartRate: Int? = null,
) {
    val fields = remember(exercise.id) { fieldsOf(exercise) }
    var figures by remember(exercise.id, set.setNo, target) { mutableStateOf(target) }
    var touched by remember(exercise.id, set.setNo) { mutableStateOf(false) }
    var ringed by remember(exercise.id, set.setNo) { mutableStateOf(fields.firstOrNull()) }
    val haptics = LocalHapticFeedback.current
    val focus = remember { FocusRequester() }
    var turned by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(exercise.id, set.setNo) { runCatching { focus.requestFocus() } }

    val beat = if (fields.contains(Field.WEIGHT) && fields.contains(Field.REPS)) {
        BeatLastTime.forSet(exercise, set.setNo, figures.load?.let { counted(exercise, set, it) }, set.kind ?: "WORKING")
    } else {
        null
    }

    ScreenScaffold { padding ->
        Box(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(start = 12.dp, end = 12.dp, bottom = 36.dp)
                    .onRotaryScrollEvent { event ->
                        val field = ringed ?: return@onRotaryScrollEvent false
                        turned += event.verticalScrollPixels
                        // One click of the bezel is about 30 pixels of scroll.
                        val clicks = (turned / 30f).toInt()
                        if (clicks != 0) {
                            turned -= clicks * 30f
                            figures = step(figures, field, clicks, exercise)
                            touched = true
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                        true
                    }
                    .focusRequester(focus)
                    .focusable(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                chip?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HeartRateLine(heartRate)
                Text(
                    exercise.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                val of = stringResource(R.string.set_of, set.setNo, exercise.sets.size)
                val last = lastLine(set)?.let { stringResource(R.string.last_time, it) }
                Text(
                    listOfNotNull(of, if (set.warmUp) stringResource(R.string.warm_up) else null, last).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    fields.forEach { field ->
                        FigureBox(
                            text = figureText(field, figures),
                            label = labelOf(field, exercise),
                            ringed = ringed == field,
                            target = !touched && !set.done,
                            onClick = { ringed = field },
                        )
                    }
                }
                if (!touched && !set.done) {
                    Text(
                        stringResource(R.string.target),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                when (beat) {
                    is BeatLastTime.With -> Text(
                        stringResource(R.string.beat_with, beat.reps),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    is BeatLastTime.Already -> Text(
                        stringResource(R.string.beat_already),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    null -> {}
                }
            }
            // Done at the bottom edge logs the set as shown.
            EdgeButton(
                onClick = { onDone(figures) },
                modifier = Modifier.align(Alignment.BottomCenter),
                buttonSize = EdgeButtonSize.Small,
            ) {
                Text(stringResource(if (set.done) R.string.logged else R.string.done))
            }
        }
    }
}

@Composable
private fun FigureBox(text: String, label: String, ringed: Boolean, target: Boolean, onClick: () -> Unit) {
    val ring = if (ringed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer
    Column(
        modifier = Modifier
            .border(2.dp, ring, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.displaySmall,
            color = if (target) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun figureText(field: Field, f: Figures) = when (field) {
    Field.WEIGHT -> Format.number(f.load)
    Field.REPS -> Format.reps(f.reps)
    Field.TIME -> Format.clock(f.seconds)
    Field.DISTANCE -> Format.distance(f.meters)
    Field.COUNT -> Format.reps(f.count)
    Field.NUMBER -> Format.number(f.value)
}

@Composable
private fun labelOf(field: Field, exercise: Exercise) = when (field) {
    Field.WEIGHT -> Format.unit(exercise.weightUnit)
    Field.REPS -> stringResource(R.string.reps)
    Field.TIME -> ""
    Field.DISTANCE -> ""
    Field.COUNT -> stringResource(R.string.count_label)
    Field.NUMBER -> stringResource(R.string.number_label)
}

/** Last time's same set, as "57.5 × 8". */
private fun lastLine(set: SetRow): String? {
    val last = set.last ?: return null
    return when {
        last.enteredAmount != null && last.reps != null -> "${Format.number(last.enteredAmount)} × ${last.reps}"
        last.reps != null -> "${last.reps}"
        last.durationSeconds != null -> Format.clock(last.durationSeconds)
        last.distanceMeters != null -> Format.distance(last.distanceMeters)
        last.count != null -> "${last.count}"
        last.value != null -> Format.number(last.value)
        else -> null
    }
}

/** The weight counted for [amount], as the phone would count it, for reps to beat last time. */
private fun counted(exercise: Exercise, set: SetRow, amount: Double): Double {
    set.suggestion?.let { s -> if (s.amount != null && s.load != null && abs(s.amount - amount) < 1e-9) return s.load }
    return if (exercise.weightUnit == "LB") amount * 0.45359237 else amount
}
