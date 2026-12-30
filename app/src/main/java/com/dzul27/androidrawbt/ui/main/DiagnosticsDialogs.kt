package com.dzul27.androidrawbt.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.dzul27.androidrawbt.R
import com.dzul27.androidrawbt.bluetooth.PrinterDiagnostics
import com.dzul27.androidrawbt.bluetooth.PrinterProbes
import com.dzul27.androidrawbt.bluetooth.ProbeResult
import com.dzul27.androidrawbt.ui.DiagnosticsDialog
import com.dzul27.androidrawbt.ui.MainViewModel
import com.dzul27.androidrawbt.ui.copyText

/** Renders whichever printer diagnostics dialog [dialog] describes. */
@Composable
fun DiagnosticsDialogHost(dialog: DiagnosticsDialog?, vm: MainViewModel) {
    when (dialog) {
        null -> Unit
        DiagnosticsDialog.Intro -> AlertDialog(
            onDismissRequest = vm::closeDiagnostics,
            title = { Text(stringResource(R.string.diag_title)) },
            text = { Text(stringResource(R.string.diag_intro, PrinterProbes.COUNT)) },
            confirmButton = { TextButton(onClick = vm::runDiagnostics) { Text(stringResource(R.string.diag_start)) } },
            dismissButton = { TextButton(onClick = vm::closeDiagnostics) { Text(stringResource(R.string.cancel)) } },
        )

        is DiagnosticsDialog.Running -> {
            KeepScreenOn()
            AlertDialog(
                onDismissRequest = {},
                title = { Text(stringResource(R.string.diag_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        LinearProgressIndicator(
                            progress = { (dialog.number - 1f) / PrinterProbes.COUNT },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(stringResource(R.string.diag_running, dialog.number, PrinterProbes.COUNT))
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = vm::closeDiagnostics) { Text(stringResource(R.string.cancel)) } },
            )
        }

        is DiagnosticsDialog.Done -> {
            val context = LocalContext.current
            AlertDialog(
                // Only the Close button discards the results; a stray tap outside must not.
                onDismissRequest = {},
                title = { Text(stringResource(R.string.diag_done_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.diag_done_body))
                        LazyColumn(Modifier.heightIn(max = 320.dp)) {
                            items(dialog.run.results, key = { it.number }) { result ->
                                ResultRow(
                                    result = result,
                                    checked = result.number in dialog.printed,
                                    onToggle = { vm.setProbePrinted(result.number, it) },
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        copyText(context, PrinterDiagnostics.report(dialog.run, dialog.printed))
                    }) { Text(stringResource(R.string.diag_copy)) }
                },
                dismissButton = { TextButton(onClick = vm::closeDiagnostics) { Text(stringResource(R.string.close)) } },
            )
        }
    }
}

@Composable
private fun ResultRow(result: ProbeResult, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = result.connected, role = Role.Checkbox, onValueChange = onToggle)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = result.connected)
        Column {
            Text(stringResource(R.string.diag_label, result.number), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(
                    when {
                        result.sent -> R.string.diag_sent
                        result.connected -> R.string.diag_send_failed
                        else -> R.string.diag_not_connected
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (result.sent) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}
