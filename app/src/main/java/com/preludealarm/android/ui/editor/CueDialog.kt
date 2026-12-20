package com.preludealarm.android.ui.editor

import com.preludealarm.android.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import com.preludealarm.android.mqtt.cueTopic
import com.preludealarm.android.ui.AutomationDialog
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.CueProblem
import com.preludealarm.android.model.cueProblems
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CueDialog(
    alarm: Alarm,
    cue: Cue?,
    knownNames: List<String>,
    device: String,
    onDismiss: () -> Unit,
    onSave: (Cue) -> Unit,
    onDelete: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(cue?.name.orEmpty()) }
    var anchor by rememberSaveable { mutableStateOf(cue?.anchor ?: Anchor.ALARM_TIME) }
    var before by rememberSaveable { mutableStateOf((cue?.offsetMinutes ?: -1) < 0) }
    var hours by rememberSaveable { mutableStateOf(cue?.let { (abs(it.offsetMinutes) / 60).toString() } ?: "0") }
    var minutes by rememberSaveable { mutableStateOf(cue?.let { (abs(it.offsetMinutes) % 60).toString() } ?: "30") }
    var retry by rememberSaveable { mutableStateOf((cue?.retryWindowMinutes ?: Cue.DEFAULT_RETRY_WINDOW_MINUTES).toString()) }
    var suggestionsOpen by rememberSaveable { mutableStateOf(false) }
    var showAutomation by rememberSaveable { mutableStateOf(false) }

    val effectiveBefore = before && anchor == Anchor.ALARM_TIME
    val magnitude = (hours.toIntOrNull() ?: -1).let { h -> if (h < 0) null else minutes.toIntOrNull()?.takeIf { it in 0..59 }?.let { h * 60 + it } }
    val candidate = Cue(
        id = cue?.id ?: 0,
        name = name,
        anchor = anchor,
        offsetMinutes = (magnitude ?: 0) * if (effectiveBefore) -1 else 1,
        retryWindowMinutes = retry.toIntOrNull() ?: 0,
    )
    val problems = alarm.cueProblems(candidate)
    val nameError = when {
        name.isEmpty() -> null
        CueProblem.INVALID_NAME in problems -> stringResource(R.string.name_rule)
        CueProblem.DUPLICATE_NAME in problems -> stringResource(R.string.name_duplicate)
        else -> null
    }
    val offsetError = when {
        magnitude == null -> stringResource(R.string.offset_invalid)
        CueProblem.OFFSET_TOO_LARGE in problems -> stringResource(R.string.offset_too_large)
        else -> null
    }
    val valid = problems.isEmpty() && magnitude != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (cue == null) R.string.new_cue else R.string.edit_cue)) },
        confirmButton = { TextButton(enabled = valid, onClick = { onSave(candidate) }) { Text(stringResource(R.string.done)) } },
        dismissButton = {
            Row {
                if (cue != null) TextButton(onClick = onDelete) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                val suggestions = knownNames.filter { it != cue?.name && it.contains(name) && alarm.cues.none { c -> c.name == it } }
                ExposedDropdownMenuBox(expanded = suggestionsOpen && suggestions.isNotEmpty(), onExpandedChange = { suggestionsOpen = it }) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.trim(); suggestionsOpen = true },
                        label = { Text(stringResource(R.string.name)) },
                        singleLine = true,
                        isError = nameError != null,
                        supportingText = { Text(nameError ?: stringResource(R.string.topic_hint, cueTopic(device, name.ifEmpty { "…" }))) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
                    )
                    ExposedDropdownMenu(expanded = suggestionsOpen && suggestions.isNotEmpty(), onDismissRequest = { suggestionsOpen = false }) {
                        suggestions.forEach { suggestion ->
                            DropdownMenuItem(text = { Text(suggestion) }, onClick = { name = suggestion; suggestionsOpen = false })
                        }
                    }
                }
                TextButton(
                    onClick = { showAutomation = true },
                    enabled = name.isNotEmpty() && CueProblem.INVALID_NAME !in problems,
                    contentPadding = ButtonDefaults.TextButtonWithIconContentPadding,
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.ha_automation))
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.anchor), style = MaterialTheme.typography.labelLarge)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SegmentedButton(selected = anchor == Anchor.ALARM_TIME, onClick = { anchor = Anchor.ALARM_TIME }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
                            Text(stringResource(R.string.anchor_alarm_time))
                        }
                        SegmentedButton(
                            selected = anchor == Anchor.DISMISSAL,
                            onClick = { anchor = Anchor.DISMISSAL },
                            enabled = !alarm.silent,
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                        ) { Text(stringResource(R.string.anchor_dismissal)) }
                    }
                    if (CueProblem.DISMISSAL_ON_SILENT in problems) {
                        Text(stringResource(R.string.silent_never_dismissed), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.offset), style = MaterialTheme.typography.labelLarge)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = effectiveBefore,
                            onClick = { before = true },
                            enabled = anchor == Anchor.ALARM_TIME,
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                        ) { Text(stringResource(R.string.before)) }
                        SegmentedButton(selected = !effectiveBefore, onClick = { before = false }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(R.string.after)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NumberField(hours, { hours = it }, stringResource(R.string.hours), offsetError != null, Modifier.weight(1f))
                        NumberField(minutes, { minutes = it }, stringResource(R.string.minutes), offsetError != null, Modifier.weight(1f))
                    }
                    if (offsetError != null) Text(offsetError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                OutlinedTextField(
                    value = retry,
                    onValueChange = { retry = it.filter(Char::isDigit).take(4) },
                    label = { Text(stringResource(R.string.retry_window)) },
                    singleLine = true,
                    isError = CueProblem.INVALID_RETRY_WINDOW in problems,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    )
    if (showAutomation) AutomationDialog(cueName = name, topic = cueTopic(device, name), onDismiss = { showAutomation = false })
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String, isError: Boolean, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit).take(2)) },
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}
