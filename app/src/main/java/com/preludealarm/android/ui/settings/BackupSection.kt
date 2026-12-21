package com.preludealarm.android.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.preludealarm.android.R
import com.preludealarm.android.ui.ConfirmDialog
import com.preludealarm.android.ui.IconText
import com.preludealarm.android.ui.formatDateTime
import java.time.LocalDate

@Composable
fun BackupSection(vm: BackupViewModel, snackbar: SnackbarHostState) {
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { if (it != null) vm.export(it) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) vm.read(it) }

    SectionTitle(Icons.Outlined.SettingsBackupRestore, stringResource(R.string.backup))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = { export.launch("prelude-alarm-${LocalDate.now()}.json") }, modifier = Modifier.weight(1f)) {
            IconText(Icons.Outlined.FileUpload, stringResource(R.string.export))
        }
        // Not every file provider knows the type of the exported files.
        OutlinedButton(onClick = { import.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) {
            IconText(Icons.Outlined.FileDownload, stringResource(R.string.import_action))
        }
    }
    vm.result?.let { result ->
        val message = stringResource(result.message)
        LaunchedEffect(result) {
            snackbar.showSnackbar(message)
            vm.clearResult()
        }
    }
    vm.pending?.let { ImportDialog(it, onConfirm = vm::confirmImport, onDismiss = vm::cancelImport) }
}

@Composable
private fun ImportDialog(import: PendingImport, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val count = import.backup.alarms.size
    val text = listOfNotNull(
        formatDateTime(LocalContext.current, import.backup.exportedAt) + " · " + pluralStringResource(R.plurals.alarm_count, count, count),
        stringResource(R.string.import_replaces),
        if (import.passwordMissing) stringResource(R.string.import_password_missing) else null,
        if (import.soundsMissing) stringResource(R.string.import_sounds_missing) else null,
    )
    ConfirmDialog(stringResource(R.string.import_title), text.joinToString("\n\n"), stringResource(R.string.replace), onConfirm, onDismiss)
}
