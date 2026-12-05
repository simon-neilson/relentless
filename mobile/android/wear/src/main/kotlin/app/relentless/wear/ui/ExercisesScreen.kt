package app.relentless.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import app.relentless.wear.R
import app.relentless.wear.link.Session

/**
 * The session's exercises (FR-WATCH-07), each with its sets done; a tap goes to its next set.
 * Below them: Add a set and Do again on the exercise you're on, Finish, which asks once when
 * sets are left, and Discard session, which always asks first, as the phone does, so a session
 * that counts isn't lost to a stray tap.
 */
@Composable
fun ExercisesScreen(
    session: Session,
    current: Int,
    onOpen: (Int) -> Unit,
    onAddSet: (again: Boolean) -> Unit,
    onFinish: () -> Unit,
    onDiscard: () -> Unit = {},
    confirmingDiscard: Boolean = false,
) {
    val list = rememberTransformingLazyColumnState()
    val left = session.exercises.sumOf { e -> e.sets.count { !it.done } }
    var asked by remember { mutableStateOf(false) }
    var discarding by remember(confirmingDiscard) { mutableStateOf(confirmingDiscard) }
    val logged = session.exercises.sumOf { e -> e.sets.count { it.done } }
    ScreenScaffold(scrollState = list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding) {
            items(session.exercises.size) { i ->
                val e = session.exercises[i]
                Button(
                    onClick = { onOpen(i) },
                    label = { Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    secondaryLabel = { Text(stringResource(R.string.sets_done, e.sets.count { it.done }, e.sets.size)) },
                    colors = if (i == current) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
                )
            }
            item { FilledTonalButton(onClick = { onAddSet(false) }, label = { Text(stringResource(R.string.add_set)) }) }
            item { FilledTonalButton(onClick = { onAddSet(true) }, label = { Text(stringResource(R.string.do_again)) }) }
            item {
                FilledTonalButton(
                    onClick = {
                        if (left > 0 && !asked) asked = true else onFinish()
                    },
                    label = {
                        Text(
                            if (left > 0 && asked) stringResource(R.string.finish_sets_left, left) else stringResource(R.string.finish),
                        )
                    },
                )
            }
            item {
                FilledTonalButton(
                    onClick = { discarding = true },
                    label = { Text(stringResource(R.string.discard_session), color = MaterialTheme.colorScheme.error) },
                )
            }
        }
        AlertDialog(
            visible = discarding,
            onDismissRequest = { discarding = false },
            title = { Text(stringResource(R.string.discard_title), textAlign = TextAlign.Center) },
            text = {
                Text(
                    pluralStringResource(R.plurals.discard_body, logged, logged),
                    textAlign = TextAlign.Center,
                )
            },
            confirmButton = {
                AlertDialogDefaults.ConfirmButton(onClick = {
                    discarding = false
                    onDiscard()
                })
            },
            dismissButton = { AlertDialogDefaults.DismissButton(onClick = { discarding = false }) },
        )
    }
}
