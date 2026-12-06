package app.relentless.wear.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.relentless.wear.R
import kotlinx.coroutines.delay

/** How long the splash plays before the app shows; a tap ends it at once. */
const val SPLASH_MILLIS = 900L

/**
 * The splash as the app opens (NFR-UX-07): the Relentless mark, its R and full stop, while the
 * brand ring draws itself round it, as on the phone (DESIGN.md §5), cut short to suit a watch.
 * The app loads underneath, so it delays nothing. With animations off, the ring shows whole.
 */
@Composable
fun Splash(onDone: () -> Unit) {
    val ring = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        ring.animateTo(1f, tween(SPLASH_MILLIS.toInt() - 150, delayMillis = 100, easing = FastOutSlowInEasing))
        delay(150)
        onDone()
    }
    val brand = listOf(colorResource(R.color.gradient_brand_0), colorResource(R.color.gradient_brand_1), colorResource(R.color.gradient_brand_2))
    val track = colorResource(R.color.surface_track)
    val stop = colorResource(R.color.accent_blue)
    val label = stringResource(R.string.app_name)
    Box(
        Modifier
            .fillMaxSize()
            .background(colorResource(R.color.bg_base))
            .clickable(onClick = onDone)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(RING_DP.dp)) {
            brandRing(ring.value, brand, track)
            val mark = size.width * MARK_IN_RING
            val corner = Offset((size.width - mark) / 2, (size.height - mark) / 2)
            brandMark(corner, mark, brand, stop)
        }
    }
}

private const val RING_DP = 96
private const val MARK_IN_RING = 56f / 132f
private const val RING_END = 0.83f

/** The brand ring: a faint track, and a gradient arc from the top, clockwise, [progress] of the way. */
private fun DrawScope.brandRing(progress: Float, brand: List<Color>, track: Color) {
    val stroke = size.width * 8f / 132f
    val inset = stroke / 2
    val arcSize = Size(size.width - stroke, size.height - stroke)
    drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
    val sweep = 360f * RING_END * progress
    if (sweep <= 0f) return
    rotate(-90f) {
        drawArc(
            // Back to blue just before the top, so the start's round cap stays blue.
            Brush.sweepGradient(0f to brand[0], RING_END * 0.55f to brand[1], RING_END to brand[2], 0.96f to brand[2], 1f to brand[0]),
            0f,
            sweep,
            false,
            Offset(inset, inset),
            arcSize,
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

/** The mark: a monoline R lit from blue to white, and its full stop (mobile/lib/ui/brand_geometry.dart). */
private fun DrawScope.brandMark(at: Offset, unit: Float, brand: List<Color>, stop: Color) {
    fun p(x: Float, y: Float) = Offset(at.x + x * unit, at.y + y * unit)
    val stroke = 0.13f
    val stem = 0.225f
    val top = 0.24f
    val bottom = 0.76f
    val turn = 0.42f
    val radius = 0.135f
    val waist = top + 2 * radius
    val path = Path().apply {
        p(stem, bottom).let { moveTo(it.x, it.y) }
        p(stem, top).let { lineTo(it.x, it.y) }
        p(turn, top).let { lineTo(it.x, it.y) }
        val corner = p(turn - radius, top)
        arcTo(androidx.compose.ui.geometry.Rect(corner, Size(2 * radius * unit, 2 * radius * unit)), -90f, 180f, false)
        p(stem, waist).let { lineTo(it.x, it.y) }
        p(0.36f, waist).let { moveTo(it.x, it.y) }
        p(0.555f, bottom).let { lineTo(it.x, it.y) }
    }
    val inkTop = p(0f, top - stroke / 2).y
    val inkBottom = p(0f, bottom + stroke / 2).y
    drawPath(
        path,
        Brush.verticalGradient(0f to brand[2], 0.45f to brand[1], 1f to brand[0], startY = inkTop, endY = inkBottom),
        style = Stroke(stroke * unit, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    val stopRadius = 0.085f
    drawCircle(stop, stopRadius * unit, p(0.755f, bottom + stroke / 2 - stopRadius))
}
