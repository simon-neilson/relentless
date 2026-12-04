package app.relentless.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import app.relentless.wear.R
import app.relentless.wear.link.Session

/**
 * The session's exercises (FR-WATCH-07), each with its sets done; a tap goes to its next set.
 * Below them: Add a set and Do again on the exercise you're on, and Finish, which asks once when
 * sets are left.
 */
@Composable
fun ExercisesScreen(
    session: Session,
    current: Int,
    onOpen: (Int) -> Unit,
    onAddSet: (again: Boolean) -> Unit,
    onFinish: () -> Unit,
) {
    val list = rememberTransformingLazyColumnState()
    val left = session.exercises.sumOf { e -> e.sets.count { !it.done } }
    var asked by remember { mutableStateOf(false) }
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
        }
    }
}
