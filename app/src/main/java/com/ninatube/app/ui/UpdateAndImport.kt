package com.ninatube.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ninatube.app.ImportState
import com.ninatube.app.R
import com.ninatube.app.data.Release
import com.ninatube.app.data.UpdateState

/** Bandeau affiché dès qu'une nouvelle version existe ; rien sinon. */
@Composable
fun UpdateBanner(state: UpdateState, onUpdate: (Release) -> Unit) {
    val visible = state is UpdateState.Available || state is UpdateState.Downloading ||
        state is UpdateState.Installing || (state is UpdateState.Failed && state.release != null)
    if (!visible) return
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            UpdateStatus(state, onCheck = {}, onUpdate)
        }
    }
}

@Composable
fun UpdateStatus(state: UpdateState, onCheck: () -> Unit, onUpdate: (Release) -> Unit) {
    when (state) {
        UpdateState.Idle -> Line(null, R.string.update_check, onCheck)
        UpdateState.Checking -> Line(stringResource(R.string.update_checking))
        UpdateState.UpToDate -> Line(stringResource(R.string.update_none))
        is UpdateState.Available -> Line(
            stringResource(R.string.update_available, state.release.version), R.string.update_install,
        ) { onUpdate(state.release) }
        is UpdateState.Downloading -> {
            Line(stringResource(R.string.update_downloading, (state.progress * 100).toInt()))
            LinearProgressIndicator(progress = { state.progress }, Modifier.fillMaxWidth().padding(bottom = 8.dp))
        }
        is UpdateState.Installing -> Line(stringResource(R.string.update_installing))
        is UpdateState.Failed -> {
            val release = state.release
            if (release == null) Line(stringResource(R.string.update_check_failed), R.string.retry, onCheck)
            else Line(stringResource(R.string.update_failed), R.string.retry) { onUpdate(release) }
        }
    }
}

@Composable
private fun Line(text: String?, action: Int? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (text != null) Text(text, Modifier.weight(1f))
        if (action != null) FilledTonalButton(onAction) { Text(stringResource(action)) }
    }
}

@Composable
fun ImportDialog(state: ImportState, onRequest: () -> Unit, onChoose: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.import_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                when (state) {
                    ImportState.Running -> {
                        Text(stringResource(R.string.import_running))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    is ImportState.Done -> Text(stringResource(R.string.import_done, state.videos, state.channels))
                    else -> {
                        if (state == ImportState.Failed) {
                            Text(stringResource(R.string.import_failed), color = MaterialTheme.colorScheme.error)
                        }
                        Text(stringResource(R.string.import_intro))
                        Text(stringResource(R.string.import_step_1))
                        FilledTonalButton(onRequest) { Text(stringResource(R.string.import_request)) }
                        Text(stringResource(R.string.import_step_2))
                        Text(stringResource(R.string.import_step_3))
                        Text(stringResource(R.string.import_step_4))
                    }
                }
            }
        },
        confirmButton = {
            if (state == ImportState.Idle || state == ImportState.Failed) {
                Button(onChoose) { Text(stringResource(R.string.import_choose)) }
            }
        },
        dismissButton = {
            if (state != ImportState.Running) TextButton(onClose) { Text(stringResource(R.string.close)) }
        },
    )
}
