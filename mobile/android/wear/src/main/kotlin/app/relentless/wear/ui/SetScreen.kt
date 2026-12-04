package app.relentless.wear.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.wear.compose.material3.CompactButton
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
import kotlinx.coroutines.delay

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
 * figure, a tap rings another, pressing and holding one opens the number pad, and Done at the
 * bottom edge logs it as shown. A timed set has a timer: it counts down to its time and buzzes
 * ([onTimerEnd]), or counts up when it has none. A watch with no bezel gets − and + ([stepButtons]).
 */
@Composable
fun SetScreen(
    exercise: Exercise,
    set: SetRow,
    target: Figures,
    chip: String?,
    onDone: (Figures) -> Unit,
    heartRate: Int? = null,
    stepButtons: Boolean = false,
    onTimerEnd: () -> Unit = {},
    clock: () -> Long = System::currentTimeMillis,
    timerStartedAt: Long? = null,
) {
    val fields = remember(exercise.id) { fieldsOf(exercise) }
    var figures by remember(exercise.id, set.setNo, target) { mutableStateOf(target) }
    var touched by remember(exercise.id, set.setNo) { mutableStateOf(false) }
    var ringed by remember(exercise.id, set.setNo) { mutableStateOf(fields.firstOrNull()) }
    var pad by remember(exercise.id, set.setNo) { mutableStateOf<Field?>(null) }
    // The timer: when it started, and the time it aims for, if any.
    var timerFrom by remember(exercise.id, set.setNo) { mutableStateOf(timerStartedAt) }
    var aim by remember(exercise.id, set.setNo) { mutableStateOf(target.seconds) }
    var now by remember { mutableLongStateOf(clock()) }
    val elapsed = timerFrom?.let { ((now - it) / 1000).toInt().coerceAtLeast(0) }
    LaunchedEffect(timerFrom) {
        val from = timerFrom ?: return@LaunchedEffect
        var buzzed = false
        while (true) {
            now = clock()
            val goal = aim
            if (!buzzed && goal != null && goal > 0 && now - from >= goal * 1000L) {
                buzzed = true
                onTimerEnd()
            }
            delay(250)
        }
    }
    val shown = if (elapsed != null) figures.copy(seconds = Typing.clock(elapsed, aim)) else figures
    fun stopTimer(): Figures {
        val ran = elapsed ?: return figures
        timerFrom = null
        touched = true
        figures = figures.copy(seconds = ran)
        return figures
    }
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
                            text = figureText(field, shown),
                            label = labelOf(field, exercise),
                            ringed = ringed == field,
                            target = !touched && !set.done && elapsed == null,
                            onClick = { ringed = field },
                            onLongClick = { if (elapsed == null || field != Field.TIME) pad = field },
                        )
                    }
                    // A timed set's timer, beside its time.
                    if (Field.TIME in fields && !set.done) {
                        CompactButton(
                            modifier = Modifier.align(Alignment.CenterVertically),
                            onClick = {
                                if (elapsed != null) {
                                    stopTimer()
                                } else {
                                    aim = figures.seconds
                                    now = clock()
                                    timerFrom = now
                                }
                            },
                        ) {
                            Text(stringResource(if (elapsed != null) R.string.stop else R.string.start))
                        }
                    }
                }
                if (stepButtons && ringed != null && Field.TIME !in fields) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(-1 to R.string.minus, 1 to R.string.plus).forEach { (clicks, label) ->
                            CompactButton(onClick = {
                                figures = step(figures, ringed!!, clicks, exercise)
                                touched = true
                            }) { Text(stringResource(label)) }
                        }
                    }
                }
                if (!touched && !set.done && elapsed == null && !stepButtons) {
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
                onClick = { onDone(stopTimer()) },
                modifier = Modifier.align(Alignment.BottomCenter),
                buttonSize = EdgeButtonSize.Small,
            ) {
                Text(stringResource(if (set.done) R.string.logged else R.string.done))
            }
            pad?.let { field ->
                NumberPad(field, padLabel(field, exercise)) { text ->
                    val typed = Typing.typed(figures, field, text)
                    if (typed != figures) {
                        figures = typed
                        touched = true
                    }
                    pad = null
                }
            }
        }
    }
}

@Composable
private fun padLabel(field: Field, exercise: Exercise) =
    if (field == Field.TIME) stringResource(R.string.seconds_label) else labelOf(field, exercise)

@Composable
private fun FigureBox(
    text: String,
    label: String,
    ringed: Boolean,
    target: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val ring = if (ringed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer
    Column(
        modifier = Modifier
            .border(2.dp, ring, RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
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
