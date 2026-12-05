package app.relentless.wear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import app.relentless.wear.R

/**
 * The rest after a set (FR-WATCH-05): a ring that empties, the time left, the rest's whole length
 * under it ("of 2:30"), the set up next, −15 s, +15 s and Skip. The bezel moves it by 15 s too, a
 * tick on the wrist each.
 */
@Composable
fun RestScreen(
    secondsLeft: Int,
    total: Int,
    upNext: String?,
    chip: String?,
    onChange: (Int) -> Unit,
    onSkip: () -> Unit,
    heartRate: Int? = null,
) {
    val haptics = LocalHapticFeedback.current
    val focus = remember { FocusRequester() }
    val bezel = rememberBezelClicks()
    // The bezel turns what has focus: take it on showing, and again whenever the watch's window
    // gets focus back, say after a permission prompt.
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowFocused) { runCatching { focus.requestFocus() } }
    ScreenScaffold { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .onRotaryScrollEvent { event ->
                    val clicks = bezel.of(event.verticalScrollPixels, event.uptimeMillis)
                    if (clicks != 0) {
                        onChange(clicks * 15)
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                    true
                }
                .focusRequester(focus)
                // Only the page in view takes the bezel (see WatchApp).
                .requestFocusOnHierarchyActive()
                .focusable(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(
                progress = { if (total <= 0) 0f else secondsLeft.coerceAtLeast(0) / total.toFloat() },
                modifier = Modifier.fillMaxSize().padding(2.dp),
                strokeWidth = 6.dp,
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, bottom = 50.dp),
            ) {
                chip?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HeartRateLine(heartRate)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompactButton(onClick = { onChange(-15) }) { Text(stringResource(R.string.minus_15)) }
                    Text(Format.clock(secondsLeft), style = MaterialTheme.typography.displaySmall)
                    CompactButton(onClick = { onChange(15) }) { Text(stringResource(R.string.plus_15)) }
                }
                // The whole rest, which the bezel changes, beside what's left of it.
                Text(
                    stringResource(R.string.rest_of, Format.clock(total)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    upNext?.let { stringResource(R.string.up_next, it) } ?: stringResource(R.string.all_done),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    // One line when the heart rate or the chip takes the room above.
                    maxLines = if (heartRate != null || chip != null) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            EdgeButton(
                onClick = onSkip,
                modifier = Modifier.align(Alignment.BottomCenter),
                buttonSize = EdgeButtonSize.Small,
            ) {
                Text(stringResource(R.string.skip))
            }
        }
    }
}
