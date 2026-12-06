package app.relentless.wear.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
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
 * large, in the target colour until touched, with reps ringed first. A click of the bezel or crown moves the ringed figure
 * one step (a rep, or the exercise's weight step), and a faint arc at the right edge says so. A
 * swipe up opens the exercise's next set and a swipe down its previous one ([onSwipe] +1 or −1),
 * with a dot for each of its sets at the left edge; a set already logged can be changed and saved. A tap rings another figure; tapping the ringed one, or pressing and holding any, opens the
 * number pad. Done at the bottom edge logs the set as shown. A timed set has a timer: it counts
 * down to its time and buzzes ([onTimerEnd]), or counts up when it has none.
 *
 * During the rest before it ([rest]), the set shows under the rest rather than behind a screen of
 * its own (FR-WATCH-05): a ring round the edge of the display empties, and the time left is ringed
 * first at the top, so the bezel moves the rest by 15 s a click as before. A tap on a figure rings
 * it instead, so the set's figures, the pad, its Rest tick and the swipes all work while resting.
 * The bottom edge says Skip until the rest is over.
 */
@Composable
fun SetScreen(
    exercise: Exercise,
    set: SetRow,
    target: Figures,
    chip: String?,
    onDone: (Figures) -> Unit,
    heartRate: Int? = null,
    onTimerEnd: () -> Unit = {},
    clock: () -> Long = System::currentTimeMillis,
    timerStartedAt: Long? = null,
    onSwipe: (Int) -> Unit = {},
    rest: RestShown? = null,
    onFigures: (Figures) -> Unit = {},
) {
    val fields = remember(exercise.id) { fieldsOf(exercise) }
    var figures by remember(exercise.id, set.setNo, target) { mutableStateOf(target) }
    var touched by remember(exercise.id, set.setNo, target) { mutableStateOf(false) }
    LaunchedEffect(figures) { onFigures(figures) }
    // Reps are ringed first, where the set has them: the figure that changes most from set to set.
    var ringed by remember(exercise.id, set.setNo) { mutableStateOf(fields.firstOrNull { it == Field.REPS } ?: fields.firstOrNull()) }
    var pad by remember(exercise.id, set.setNo) { mutableStateOf<Field?>(null) }
    // While resting, the time left is ringed first: the bezel moves the rest, as it always has.
    var restRinged by remember(exercise.id, set.setNo, rest != null) { mutableStateOf(rest != null) }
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
    val swipe by rememberUpdatedState(onSwipe)
    val focus = remember { FocusRequester() }
    val bezel = rememberBezelClicks()
    // The bezel turns what has focus: take it on showing, and again whenever the watch's window
    // gets focus back, say after a permission prompt.
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(exercise.id, set.setNo, windowFocused) { runCatching { focus.requestFocus() } }

    val beat = if (fields.contains(Field.WEIGHT) && fields.contains(Field.REPS)) {
        BeatLastTime.forSet(exercise, set.setNo, figures.load?.let { counted(exercise, set, it) }, set.kind ?: "WORKING")
    } else {
        null
    }

    // The countdown stands where the clock would, so the clock gives way to it while resting.
    ScreenScaffold(timeText = if (rest != null) ({}) else null) { padding ->
        Box(Modifier.fillMaxSize()) {
            if (rest != null) {
                RestRing(rest)
            } else if (ringed != null && Field.TIME !in fields) {
                BezelCue()
            }
            SetDots(exercise, set.setNo, Modifier.align(Alignment.CenterStart).padding(start = if (rest != null) 13.dp else 5.dp))
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(start = 6.dp, end = 6.dp, bottom = if (rest != null) 50.dp else 36.dp)
                    .onRotaryScrollEvent { event ->
                        val clicks = bezel.of(event.verticalScrollPixels, event.uptimeMillis)
                        val field = ringed
                        when {
                            clicks == 0 -> {}
                            rest != null && restRinged -> rest.onChange(clicks * 15)
                            field == null -> return@onRotaryScrollEvent false
                            else -> {
                                figures = step(figures, field, clicks, exercise)
                                touched = true
                            }
                        }
                        if (clicks != 0) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        true
                    }
                    .pointerInput(exercise.id, set.setNo) {
                        // Up for the next set, down for the one before.
                        var dragged = 0f
                        val far = SWIPE_DP.dp.toPx()
                        detectVerticalDragGestures(
                            onDragStart = { dragged = 0f },
                            onDragEnd = {
                                when {
                                    dragged < -far -> swipe(1)
                                    dragged > far -> swipe(-1)
                                }
                            },
                        ) { change, amount ->
                            dragged += amount
                            change.consume()
                        }
                    }
                    .focusRequester(focus)
                    // Only the page in view takes the bezel (see WatchApp).
                    .requestFocusOnHierarchyActive()
                    .focusable(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                chip?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (rest == null) {
                    HeartRateLine(heartRate)
                } else {
                    RestFigure(rest, ringed = restRinged, heartRate = heartRate) {
                        restRinged = true
                        runCatching { focus.requestFocus() }
                    }
                }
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
                    modifier = Modifier.fillMaxWidth().padding(vertical = if (rest != null) 3.dp else 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    fields.forEach { field ->
                        FigureBox(
                            text = figureText(field, shown),
                            label = labelOf(field, exercise),
                            ringed = ringed == field && !(rest != null && restRinged),
                            target = !touched && !set.done && elapsed == null,
                            modifier = Modifier.weight(1f, fill = false),
                            // Smaller while resting, so the rest fits above them.
                            small = rest != null,
                            onClick = {
                                val ringedNow = ringed == field && !(rest != null && restRinged)
                                restRinged = false
                                if (ringedNow && (elapsed == null || field != Field.TIME)) pad = field else ringed = field
                                // The bezel turns the ringed figure only while the set has focus.
                                runCatching { focus.requestFocus() }
                            },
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // While resting, the colour alone says target: the rest takes that line's room.
                    if (!touched && !set.done && elapsed == null && rest == null) {
                        Text(
                            stringResource(R.string.target),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    // The set's Rest tick (FR-TRN-10): a tap turns it on or off; the bezel never does.
                    if (!set.done) {
                        RestPill(off = figures.restOff) { figures = figures.copy(restOff = !figures.restOff) }
                    }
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
            // Done at the bottom edge logs the set as shown; while resting, it skips the rest.
            EdgeButton(
                onClick = { if (rest != null) rest.onSkip() else onDone(stopTimer()) },
                modifier = Modifier.align(Alignment.BottomCenter),
                // A size up while resting: the edge widens with it, so "Skip recovery" fits.
                buttonSize = if (rest != null) EdgeButtonSize.Medium else EdgeButtonSize.Small,
            ) {
                Text(
                    maxLines = 1,
                    text = stringResource(
                        when {
                            rest != null -> R.string.skip_recovery
                            !set.done -> R.string.done
                            touched -> R.string.save
                            else -> R.string.logged
                        },
                    ),
                )
            }
            pad?.let { field ->
                NumberPad(
                    field,
                    padLabel(field, exercise),
                    current = if (field == Field.TIME) "${figures.seconds ?: "–"}" else figureText(field, figures),
                    onDone = { text ->
                        val typed = Typing.typed(figures, field, text)
                        if (typed != figures) {
                            figures = typed
                            touched = true
                        }
                        pad = null
                    },
                    onCancel = { pad = null },
                )
            }
        }
    }
}

@Composable
private fun padLabel(field: Field, exercise: Exercise) =
    if (field == Field.TIME) stringResource(R.string.seconds_label) else labelOf(field, exercise)

/** A faint arc at the right edge, where the bezel turns: it moves the ringed figure. */
@Composable
private fun BezelCue() {
    val color = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
    Canvas(Modifier.fillMaxSize()) {
        val stroke = 3.dp.toPx()
        val inset = stroke / 2 + 2.dp.toPx()
        drawArc(
            color = color,
            startAngle = -22f,
            sweepAngle = 44f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(size.width - 2 * inset, size.height - 2 * inset),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}

/** How far a swipe goes to open another set. */
private const val SWIPE_DP = 24

/**
 * A dot for each set of the exercise, down the left edge: the open one bright, those logged
 * quieter, the rest faint. A cue that a swipe up or down opens another.
 */
@Composable
private fun SetDots(exercise: Exercise, open: Int, modifier: Modifier) {
    if (exercise.sets.size < 2) return
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        exercise.sets.take(MAX_DOTS).forEach { s ->
            val color = when {
                s.setNo == open -> colors.primary
                s.done -> colors.onSurfaceVariant
                else -> colors.outlineVariant
            }
            Box(Modifier.size(if (s.setNo == open) 6.dp else 5.dp).clip(CircleShape).background(color))
        }
    }
}

private const val MAX_DOTS = 10

@Composable
private fun FigureBox(
    text: String,
    label: String,
    ringed: Boolean,
    target: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    small: Boolean = false,
) {
    val ring = if (ringed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer
    Column(
        modifier = modifier
            .border(2.dp, ring, RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text,
            style = if (small) MaterialTheme.typography.displaySmall else MaterialTheme.typography.displayMedium,
            color = if (target) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun figureText(field: Field, f: Figures) = when (field) {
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

/**
 * The set's Rest tick as a small pill (FR-TRN-10): "Rest", filled, while on; "No rest", outlined,
 * while off. Kept to one line of small text so the set's other lines still fit above Done.
 */
@Composable
private fun RestPill(off: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (off) Color.Transparent else colors.surfaceContainer)
            .border(1.dp, if (off) colors.outline else Color.Transparent, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 2.dp),
    ) {
        Text(
            stringResource(if (off) R.string.rest_pill_off else R.string.rest_pill),
            style = MaterialTheme.typography.labelSmall,
            color = if (off) colors.onSurfaceVariant else colors.onSurface,
        )
    }
}
