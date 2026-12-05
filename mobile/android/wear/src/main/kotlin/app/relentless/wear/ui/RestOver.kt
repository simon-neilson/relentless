package app.relentless.wear.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import app.relentless.wear.R
import app.relentless.wear.link.Exercise
import app.relentless.wear.link.SetRow
import app.relentless.wear.session.Figures
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long "Rest over" shows before the set it names opens. */
const val REST_OVER_MILLIS = 1_600L

/**
 * The rest is over (FR-WATCH-05): the screen's edge flares twice, with the buzz, and the next set's
 * figures zoom in large over "Rest over". It opens the set after [REST_OVER_MILLIS], or at once on a
 * tap. With animations off on the watch, it shows still.
 */
@Composable
fun RestOver(exercise: Exercise, set: SetRow, target: Figures, onDone: () -> Unit) {
    val flare = remember { Animatable(0f) }
    val zoom = remember { Animatable(1.5f) }
    LaunchedEffect(Unit) {
        launch { zoom.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)) }
        launch {
            repeat(2) {
                flare.animateTo(1f, tween(110))
                flare.animateTo(0f, tween(330, easing = FastOutSlowInEasing))
            }
        }
        delay(REST_OVER_MILLIS)
        onDone()
    }
    val edge = MaterialTheme.colorScheme.primary
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .clickable(onClick = onDone)
            .semantics { liveRegion = LiveRegionMode.Polite },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val width = 14.dp.toPx() * flare.value
            if (width > 0f) {
                drawCircle(
                    color = edge,
                    radius = size.minDimension / 2 - width / 2,
                    style = Stroke(width),
                    alpha = 0.4f + 0.6f * flare.value,
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 22.dp).scale(zoom.value),
        ) {
            Text(
                stringResource(R.string.rest_over_set, exercise.name, set.setNo, exercise.sets.size),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                bigFigures(exercise, target),
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
            )
            Text(
                stringResource(R.string.rest_over).uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** "62.5 × 8" for weight and reps, else the set's first figure; "–" where none is set. */
internal fun bigFigures(exercise: Exercise, target: Figures): String {
    val fields = fieldsOf(exercise)
    return if (Field.WEIGHT in fields && Field.REPS in fields) {
        "${figureText(Field.WEIGHT, target)} × ${figureText(Field.REPS, target)}"
    } else {
        fields.firstOrNull()?.let { figureText(it, target) } ?: "✓"
    }
}
