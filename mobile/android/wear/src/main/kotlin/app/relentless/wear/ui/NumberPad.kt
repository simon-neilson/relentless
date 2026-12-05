package app.relentless.wear.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import app.relentless.wear.R

/**
 * The number pad, from tapping the ringed figure or pressing and holding any (FR-WATCH-04): for a
 * figure the bezel would take too long to reach. It shows the figure as it is now ([current]) above
 * what's typed. OK keeps what was typed (nothing typed keeps it as it was); the cross, or swiping
 * back, closes it and keeps the figure as it was.
 */
@Composable
fun NumberPad(field: Field, label: String, current: String, onDone: (String) -> Unit, onCancel: () -> Unit) {
    var text by remember(field) { mutableStateOf("") }
    // Swiping back closes the pad, not the app.
    BackHandler(onBack = onCancel)
    val keys = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf(if (Typing.decimal(field)) "." else "", "0", Typing.BACK),
    )
    val unit = if (label.isEmpty()) "" else " $label"
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(
            // Clear of the time at the top and OK at the bottom edge.
            modifier = Modifier.fillMaxSize().padding(top = 26.dp, bottom = 42.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable(onClickLabel = stringResource(R.string.cancel), onClick = onCancel),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.pad_cancel), style = MaterialTheme.typography.labelMedium)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text.ifEmpty { "–" } + unit,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        stringResource(R.string.pad_now, current + unit),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            keys.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { key -> Key(key) { text = Typing.press(text, key, field) } }
                }
            }
        }
        EdgeButton(
            onClick = { onDone(text) },
            modifier = Modifier.align(Alignment.BottomCenter),
            buttonSize = EdgeButtonSize.ExtraSmall,
        ) {
            Text(stringResource(R.string.ok))
        }
    }
}

@Composable
private fun Key(key: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .size(width = 44.dp, height = 26.dp)
            .clip(shape)
            .then(if (key.isEmpty()) Modifier else Modifier.background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick)),
        contentAlignment = Alignment.Center,
    ) {
        Text(key, style = MaterialTheme.typography.titleSmall)
    }
}
