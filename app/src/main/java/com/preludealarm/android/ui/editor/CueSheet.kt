package com.preludealarm.android.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.preludealarm.android.R
import com.preludealarm.android.delivery.SendFailure
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.CueProblem
import com.preludealarm.android.model.cueProblems
import com.preludealarm.android.model.cueTime
import com.preludealarm.android.mqtt.cueTopic
import com.preludealarm.android.ui.AutomationDialog
import com.preludealarm.android.ui.formatCueMoment
import com.preludealarm.android.ui.formatDuration
import com.preludealarm.android.ui.formatTime
import kotlinx.coroutines.launch
import kotlin.math.abs

private enum class Moment(val label: Int, val anchor: Anchor = Anchor.ALARM_TIME) {
    BEFORE(R.string.before),
    AFTER(R.string.after),
    DISMISSAL(R.string.cue_at_dismissal, Anchor.DISMISSAL),
    MISSED(R.string.cue_if_missed, Anchor.MISSED),
}

private val OffsetPresets = listOf(0, 5, 10, 15, 30, 45, 60)
private const val PRESETS_PER_ROW = 4
private const val DEFAULT_OFFSET = 30

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CueSheet(
    alarm: Alarm,
    cue: Cue?,
    knownNames: List<String>,
    device: String,
    onDismiss: () -> Unit,
    onSave: (Cue) -> Unit,
    onDelete: () -> Unit,
    onSendTest: (Cue, (SendFailure?) -> Unit) -> Unit,
) {
    val initialOffset = cue?.offsetMinutes ?: -DEFAULT_OFFSET
    var name by rememberSaveable { mutableStateOf(cue?.name.orEmpty()) }
    var moment by rememberSaveable {
        mutableStateOf(
            when (cue?.anchor) {
                Anchor.DISMISSAL -> Moment.DISMISSAL
                Anchor.MISSED -> Moment.MISSED
                Anchor.ALARM_TIME, null -> if (initialOffset > 0) Moment.AFTER else Moment.BEFORE
            },
        )
    }
    var hours by rememberSaveable { mutableStateOf((abs(initialOffset) / 60).toString()) }
    var minutes by rememberSaveable { mutableStateOf((abs(initialOffset) % 60).toString()) }
    var custom by rememberSaveable { mutableStateOf(abs(initialOffset) !in OffsetPresets) }
    var offsetChosen by rememberSaveable { mutableStateOf(cue != null) }
    fun setOffset(offset: Int) {
        hours = (offset / 60).toString()
        minutes = (offset % 60).toString()
    }
    var retry by rememberSaveable { mutableIntStateOf(cue?.retryWindowMinutes ?: Cue.DEFAULT_RETRY_WINDOW_MINUTES) }

    val magnitude = hours.toIntOrNull()?.let { h -> minutes.toIntOrNull()?.takeIf { it in 0..59 }?.let { h * 60 + it } }
    val candidate = Cue(
        id = cue?.id ?: 0,
        name = name,
        anchor = moment.anchor,
        offsetMinutes = (magnitude ?: 0) * if (moment == Moment.BEFORE) -1 else 1,
        retryWindowMinutes = retry,
    )
    val problems = alarm.cueProblems(candidate)

    val sheet = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    fun close(then: () -> Unit) {
        if (closing) return
        closing = true
        scope.launch { sheet.hide() }.invokeOnCompletion { then() }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CueMoment(alarm, candidate.takeIf { magnitude != null })
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Moment.entries.forEach {
                        SegmentedButton(
                            selected = it == moment,
                            onClick = {
                                moment = it
                                if (!offsetChosen) setOffset(if (it.anchor == Anchor.ALARM_TIME) DEFAULT_OFFSET else 0)
                            },
                            enabled = it.anchor == Anchor.ALARM_TIME || !alarm.silent,
                            shape = SegmentedButtonDefaults.itemShape(it.ordinal, Moment.entries.size),
                            icon = {},
                            contentPadding = PaddingValues(horizontal = 6.dp),
                        ) { Text(stringResource(it.label), maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(maxFontSize = LocalTextStyle.current.fontSize)) }
                    }
                }
                if (CueProblem.NEEDS_RINGING in problems) ErrorText(stringResource(R.string.cue_needs_ringing))
                OffsetPicker(
                    offset = magnitude.takeIf { !custom },
                    atOnce = stringResource(if (moment.anchor == Anchor.ALARM_TIME) R.string.offset_on_time else R.string.offset_at_once),
                    onPick = { picked ->
                        custom = picked == null
                        offsetChosen = true
                        if (picked != null) setOffset(picked)
                    },
                )
                if (custom) {
                    val error = when {
                        magnitude == null -> stringResource(R.string.offset_invalid)
                        CueProblem.OFFSET_TOO_LARGE in problems -> stringResource(R.string.offset_too_large)
                        else -> null
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NumberField(hours, { hours = it }, stringResource(R.string.hours), error != null, Modifier.weight(1f))
                        NumberField(minutes, { minutes = it }, stringResource(R.string.minutes), error != null, Modifier.weight(1f))
                    }
                    if (error != null) ErrorText(error)
                }
                NameField(
                    name = name,
                    onChange = { name = it },
                    suggestions = knownNames.filter { it != cue?.name && it.contains(name) && alarm.cues.none { c -> c.name == it } },
                    error = when {
                        name.isEmpty() -> null
                        CueProblem.INVALID_NAME in problems -> stringResource(R.string.name_rule)
                        CueProblem.DUPLICATE_NAME in problems -> stringResource(R.string.name_duplicate)
                        else -> null
                    },
                    hint = stringResource(R.string.topic_hint, cueTopic(device, name.ifEmpty { "…" })),
                )
            }
            CueActions(
                candidate = candidate,
                topic = cueTopic(device, name),
                enabled = CueProblem.INVALID_NAME !in problems,
                onRetry = { retry = it },
                onSendTest = onSendTest,
            )
        }
        Row(Modifier.fillMaxWidth().imePadding().padding(start = 12.dp, end = 24.dp, top = 8.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (cue != null) TextButton(onClick = { close(onDelete) }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.weight(1f))
            Button(enabled = problems.isEmpty() && magnitude != null, onClick = { close { onSave(candidate) } }) { Text(stringResource(R.string.done)) }
        }
    }
}

/** The time a cue is sent at, or its delay when it depends on the ringing. */
@Composable
private fun CueMoment(alarm: Alarm, cue: Cue?) {
    val context = LocalContext.current
    val time = when {
        cue == null -> "…"
        cue.anchor == Anchor.ALARM_TIME -> alarm.cueTime(cue).let { formatTime(context, it.hour, it.minute) }
        cue.offsetMinutes == 0 -> stringResource(if (cue.anchor == Anchor.MISSED) R.string.missed else R.string.dismissal)
        else -> "+" + formatDuration(context, cue.offsetMinutes)
    }
    val description = when {
        cue == null -> ""
        cue.anchor == Anchor.DISMISSAL && cue.offsetMinutes == 0 -> stringResource(R.string.once_dismissed)
        cue.anchor == Anchor.MISSED && cue.offsetMinutes == 0 -> stringResource(R.string.once_missed)
        else -> formatCueMoment(context, cue.anchor, cue.offsetMinutes)
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(time, fontSize = 56.sp, lineHeight = 64.sp, fontWeight = FontWeight.Light, maxLines = 1)
        Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Picks a preset, or null for another offset. */
@Composable
private fun OffsetPicker(offset: Int?, atOnce: String, onPick: (Int?) -> Unit) {
    val context = LocalContext.current
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (OffsetPresets + null).chunked(PRESETS_PER_ROW).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { preset ->
                    ChoiceChip(
                        label = when (preset) {
                            null -> stringResource(R.string.offset_other)
                            0 -> atOnce
                            else -> formatDuration(context, preset)
                        },
                        selected = preset == offset,
                        onClick = { onPick(preset) },
                        container = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NameField(name: String, onChange: (String) -> Unit, suggestions: List<String>, error: String?, hint: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open && suggestions.isNotEmpty(), onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = name,
            onValueChange = { onChange(it.trim()); open = true },
            label = { Text(stringResource(R.string.name)) },
            singleLine = true,
            isError = error != null,
            supportingText = { Text(error ?: hint) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
        )
        ExposedDropdownMenu(expanded = open && suggestions.isNotEmpty(), onDismissRequest = { open = false }) {
            suggestions.forEach { suggestion ->
                DropdownMenuItem(text = { Text(suggestion) }, onClick = { onChange(suggestion); open = false })
            }
        }
    }
}

private sealed interface TestStatus {
    data object Sending : TestStatus
    data object Sent : TestStatus
    data class Failed(val reason: SendFailure) : TestStatus
}

@Composable
private fun CueActions(candidate: Cue, topic: String, enabled: Boolean, onRetry: (Int) -> Unit, onSendTest: (Cue, (SendFailure?) -> Unit) -> Unit) {
    val context = LocalContext.current
    var test by remember(candidate.name) { mutableStateOf<TestStatus?>(null) }
    var showAutomation by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 8.dp)) {
        ActionItem(
            icon = Icons.AutoMirrored.Outlined.Send,
            title = stringResource(R.string.send_test),
            enabled = enabled && test != TestStatus.Sending,
            supporting = when (val status = test) {
                null -> null
                TestStatus.Sending -> stringResource(R.string.sending_test)
                TestStatus.Sent -> stringResource(R.string.sent)
                is TestStatus.Failed -> stringResource(R.string.not_sent, stringResource(status.reason.message))
            },
            supportingColor = if (test is TestStatus.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        ) {
            test = TestStatus.Sending
            onSendTest(candidate) { failure -> test = failure?.let(TestStatus::Failed) ?: TestStatus.Sent }
        }
        ActionItem(Icons.Outlined.ContentCopy, stringResource(R.string.ha_automation), enabled) { showAutomation = true }
        MenuChoiceItem(
            Choice(
                icon = Icons.Outlined.Sync,
                title = stringResource(R.string.retry_window),
                value = candidate.retryWindowMinutes,
                presets = listOf(1, 5, 15, 30, 60, 120),
                format = { formatDuration(context, it) },
                onChange = onRetry,
            ),
        )
    }
    if (showAutomation) AutomationDialog(cueName = candidate.name, topic = topic, onDismiss = { showAutomation = false })
}

@Composable
private fun ActionItem(
    icon: ImageVector,
    title: String,
    enabled: Boolean,
    supporting: String? = null,
    supportingColor: Color = Color.Unspecified,
    onClick: () -> Unit,
) {
    val content = MaterialTheme.colorScheme.onSurface.let { if (enabled) it else it.copy(alpha = 0.38f) }
    ListItem(
        supportingContent = supporting?.let { { Text(it, color = supportingColor) } },
        leadingContent = { Icon(icon, contentDescription = null) },
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent, headlineColor = content, leadingIconColor = content),
    ) {
        Text(title)
    }
}

@Composable
private fun ErrorText(text: String) {
    Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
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
