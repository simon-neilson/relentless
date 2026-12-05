package app.relentless.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import app.relentless.wear.R
import app.relentless.wear.link.StartItem
import app.relentless.wear.link.StartList

/** What the watch asks the phone to start (FR-WATCH-02). */
sealed interface StartChoice {
    data class Session(val item: StartItem, val weekNo: Int?, val next: Boolean) : StartChoice
    data object Quick : StartChoice
    data class Type(val item: StartItem) : StartChoice
}

/** A session's size and what to beat, as the tile and the list show it: "5 exercises · 18 sets". */
@Composable
fun sizeLine(item: StartItem): String? = listOfNotNull(
    item.exercises?.let { stringResource(R.string.start_exercises, it) },
    item.sets?.let { stringResource(R.string.start_sets, it) },
).joinToString(" · ").ifEmpty { null }

/**
 * Starting from the watch (FR-WATCH-02): the next session in the block with its size and the
 * volume to beat, Choose another (any session of the block), Quick workout and the person's
 * other workout types (the phone chooses which, FR-WATCH-02). Starting needs the phone in reach;
 * after that it can be anywhere.
 */
@Composable
fun StartScreen(
    start: StartList,
    phoneNear: Boolean,
    failed: Boolean,
    onStart: (StartChoice) -> Unit,
    chooseOpen: Boolean = false,
) {
    val list = rememberTransformingLazyColumnState()
    var choosing by remember(chooseOpen) { mutableStateOf(chooseOpen) }
    val next = start.next
    ScreenScaffold(scrollState = list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding) {
            item {
                ListHeader {
                    Text(
                        stringResource(
                            when {
                                failed -> R.string.start_failed
                                !phoneNear -> R.string.start_needs_phone
                                else -> R.string.start_title
                            },
                        ),
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (next != null) {
                item {
                    Button(
                        onClick = { onStart(StartChoice.Session(next, next.weekNo, next = true)) },
                        enabled = phoneNear,
                        label = {
                            Text(
                                next.weekNo?.let { stringResource(R.string.start_week, next.name, it) } ?: next.name,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        secondaryLabel = {
                            Text(
                                listOfNotNull(
                                    sizeLine(next),
                                    next.volumeToBeat?.let { stringResource(R.string.start_beat, Format.number(it)) },
                                ).joinToString("\n"),
                            )
                        },
                    )
                }
                if (start.sessions.size > 1) {
                    item {
                        FilledTonalButton(
                            onClick = { choosing = !choosing },
                            label = { Text(stringResource(R.string.choose_another)) },
                        )
                    }
                    if (choosing) {
                        items(start.sessions.size) { i ->
                            val s = start.sessions[i]
                            FilledTonalButton(
                                onClick = { onStart(StartChoice.Session(s, next.weekNo, next = s.ref == next.ref)) },
                                enabled = phoneNear,
                                label = { Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                }
            }
            item {
                FilledTonalButton(
                    onClick = { onStart(StartChoice.Quick) },
                    enabled = phoneNear,
                    label = { Text(stringResource(R.string.quick_workout)) },
                )
            }
            items(start.types.size) { i ->
                val t = start.types[i]
                FilledTonalButton(
                    onClick = { onStart(StartChoice.Type(t)) },
                    enabled = phoneNear,
                    label = { Text(t.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            if (start.types.isEmpty() && next == null) {
                item {
                    Text(
                        stringResource(R.string.waiting_body),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
