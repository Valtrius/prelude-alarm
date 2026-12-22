package com.preludealarm.android.ui.editor

import android.content.res.Configuration
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.preludealarm.android.R
import com.preludealarm.android.settings.KeypadKind
import com.preludealarm.android.settings.TimeEntry
import com.preludealarm.android.ui.Keypad
import com.preludealarm.android.ui.SystemKeypadField
import java.text.DateFormatSymbols

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeEntryDialog(hour: Int, minute: Int, mode: TimeEntry, keypad: KeypadKind, onDismiss: () -> Unit, onConfirm: (hour: Int, minute: Int) -> Unit) {
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
    when (mode) {
        TimeEntry.DIAL -> {
            val state = rememberTimePickerState(hour, minute, is24Hour)
            AlertDialog(
                onDismissRequest = onDismiss,
                confirmButton = { TextButton(onClick = { onConfirm(state.hour, state.minute) }) { Text(stringResource(R.string.ok)) } },
                dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
                text = { TimePicker(state) },
            )
        }
        TimeEntry.KEYPAD -> KeypadDialog(hour, minute, is24Hour, keypad, onDismiss, onConfirm)
    }
}

@Composable
private fun KeypadDialog(hour: Int, minute: Int, is24Hour: Boolean, keypad: KeypadKind, onDismiss: () -> Unit, onConfirm: (Int, Int) -> Unit) {
    val shownHour = if (is24Hour) hour else (hour % 12).let { if (it == 0) 12 else it }
    var entry by rememberSaveable(stateSaver = KeypadSaver) { mutableStateOf(KeypadTime.showing(shownHour, minute)) }
    var pm by rememberSaveable { mutableStateOf(hour >= 12) }
    val valid = entry.isValid(is24Hour)
    val confirm = { onConfirm(if (is24Hour) entry.hour else entry.hour % 12 + if (pm) 12 else 0, entry.minute) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    AlertDialog(
        onDismissRequest = onDismiss,
        // The platform width is too narrow for the time and the keys side by side.
        properties = DialogProperties(usePlatformDefaultWidth = !(landscape && keypad == KeypadKind.APP)),
        confirmButton = { TextButton(enabled = valid, onClick = confirm) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        text = {
            val time = @Composable {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (keypad == KeypadKind.SYSTEM) {
                        SystemKeypadField(entry.digits, onEdit = { entry = entry.edit(it); entry.digits }, onDone = { if (valid) confirm() }) { KeypadDisplay(entry, valid) }
                    } else {
                        KeypadDisplay(entry, valid)
                    }
                    if (!is24Hour) HalfDayPicker(pm, onChange = { pm = it })
                }
            }
            val keys = @Composable { modifier: Modifier ->
                if (keypad == KeypadKind.APP) {
                    Keypad(onType = { entry = it.fold(entry, KeypadTime::type) }, onBackspace = { entry = entry.backspace() }, modifier.heightIn(max = 272.dp))
                }
            }
            if (landscape) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { time() }
                    keys(Modifier.weight(1f))
                }
            } else {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    time()
                    keys(Modifier)
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HalfDayPicker(pm: Boolean, onChange: (Boolean) -> Unit) {
    val (am, pmLabel) = DateFormatSymbols.getInstance().amPmStrings
    SingleChoiceSegmentedButtonRow(Modifier.width(200.dp)) {
        SegmentedButton(selected = !pm, onClick = { onChange(false) }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text(am) }
        SegmentedButton(selected = pm, onClick = { onChange(true) }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text(pmLabel) }
    }
}

/** Shows HH:MM, with the positions not typed yet dimmed. */
@Composable
private fun KeypadDisplay(entry: KeypadTime, valid: Boolean) {
    val typed = if (valid) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
    val pending = MaterialTheme.colorScheme.outlineVariant
    val shown = "%02d%02d".format(entry.hour, entry.minute)
    val firstTyped = 4 - entry.digits.length
    Text(
        buildAnnotatedString {
            shown.forEachIndexed { index, digit ->
                if (index == 2) withStyle(SpanStyle(color = if (entry.digits.length > 2) typed else pending)) { append(':') }
                withStyle(SpanStyle(color = if (index >= firstTyped) typed else pending)) { append(digit) }
            }
        },
        fontSize = 56.sp,
        fontWeight = FontWeight.Light,
    )
}

private val KeypadSaver = Saver<KeypadTime, String>(
    save = { it.digits },
    restore = { KeypadTime(it) },
)
