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
import java.time.LocalTime

/** Only a time that [accepts] can be confirmed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeEntryDialog(
    time: LocalTime,
    mode: TimeEntry,
    keypad: KeypadKind,
    onDismiss: () -> Unit,
    onConfirm: (LocalTime) -> Unit,
    title: String? = null,
    accepts: (LocalTime) -> Boolean = { true },
) {
    val heading: (@Composable () -> Unit)? = title?.let { { Text(it, style = MaterialTheme.typography.titleMedium) } }
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    when (mode) {
        TimeEntry.DIAL -> {
            val state = rememberTimePickerState(time.hour, time.minute, is24Hour)
            val entered = LocalTime.of(state.hour, state.minute)
            AlertDialog(
                onDismissRequest = onDismiss,
                // The platform width is too narrow for the time and the dial side by side.
                properties = DialogProperties(usePlatformDefaultWidth = !landscape),
                confirmButton = { TextButton(enabled = accepts(entered), onClick = { onConfirm(entered) }) { Text(stringResource(R.string.ok)) } },
                dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
                title = heading,
                text = { TimePicker(state) },
            )
        }
        TimeEntry.KEYPAD -> KeypadDialog(time, is24Hour, keypad, onDismiss, onConfirm, heading, accepts)
    }
}

@Composable
private fun KeypadDialog(
    time: LocalTime,
    is24Hour: Boolean,
    keypad: KeypadKind,
    onDismiss: () -> Unit,
    onConfirm: (LocalTime) -> Unit,
    heading: (@Composable () -> Unit)?,
    accepts: (LocalTime) -> Boolean,
) {
    val shownHour = if (is24Hour) time.hour else (time.hour % 12).let { if (it == 0) 12 else it }
    var entry by rememberSaveable(stateSaver = KeypadTime.SAVER) { mutableStateOf(KeypadTime.showing(shownHour, time.minute)) }
    var pm by rememberSaveable { mutableStateOf(time.hour >= 12) }
    val valid = entry.isValid(is24Hour)
    val entered = if (valid) LocalTime.of(if (is24Hour) entry.hour else entry.hour % 12 + if (pm) 12 else 0, entry.minute) else null
    val accepted = entered != null && accepts(entered)
    val confirm = { if (entered != null && accepted) onConfirm(entered) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    AlertDialog(
        onDismissRequest = onDismiss,
        // The platform width is too narrow for the time and the keys side by side.
        properties = DialogProperties(usePlatformDefaultWidth = !(landscape && keypad == KeypadKind.APP)),
        confirmButton = { TextButton(enabled = accepted, onClick = confirm) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        title = heading,
        text = {
            val display = @Composable {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (keypad == KeypadKind.SYSTEM) {
                        SystemKeypadField(entry.digits, onEdit = { entry = entry.edit(it); entry.digits }, onDone = confirm) { KeypadDisplay(entry, valid) }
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
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { display() }
                    keys(Modifier.weight(1f))
                }
            } else {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    display()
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
