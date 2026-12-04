package app.relentless.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
 * The number pad, from pressing and holding a figure (FR-WATCH-04): for a figure the bezel would
 * take too long to reach. OK keeps what was typed; swiping back keeps the figure as it was.
 */
@Composable
fun NumberPad(field: Field, label: String, onDone: (String) -> Unit) {
    var text by remember(field) { mutableStateOf("") }
    val keys = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf(if (Typing.decimal(field)) "." else "", "0", Typing.BACK),
    )
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(top = 14.dp, bottom = 44.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        ) {
            Text(
                text.ifEmpty { "–" } + if (label.isEmpty()) "" else " $label",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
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
            .size(width = 44.dp, height = 28.dp)
            .clip(shape)
            .then(if (key.isEmpty()) Modifier else Modifier.background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick)),
        contentAlignment = Alignment.Center,
    ) {
        Text(key, style = MaterialTheme.typography.titleSmall)
    }
}
