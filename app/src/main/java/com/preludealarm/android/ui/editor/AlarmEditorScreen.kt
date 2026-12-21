package com.preludealarm.android.ui.editor

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.preludealarm.android.R
import com.preludealarm.android.app
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.Occurrence
import com.preludealarm.android.model.cueProblems
import com.preludealarm.android.ui.dayInitial
import com.preludealarm.android.ui.formatDay
import com.preludealarm.android.ui.formatDuration
import com.preludealarm.android.ui.formatSeconds
import com.preludealarm.android.ui.formatTime
import com.preludealarm.android.ui.showRingsIn
import com.preludealarm.android.ui.week
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.ui.graphics.vector.ImageVector
import com.preludealarm.android.ui.IconText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmEditorScreen(alarmId: Long, onDone: () -> Unit) {
    val context = LocalContext.current
    val vm: EditorViewModel = viewModel(key = "editor-$alarmId") { EditorViewModel(context.app, alarmId) }
    val alarm = vm.draft
    var dialog by vm::dialog
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    fun save() = vm.save { id ->
        showRingsIn(context, id)
        onDone()
    }

    BackHandler { if (vm.isDirty) dialog = EditorDialog.Discard else onDone() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (vm.isNew) R.string.new_alarm else R.string.edit_alarm)) },
                navigationIcon = {
                    IconButton(onClick = { if (vm.isDirty) dialog = EditorDialog.Discard else onDone() }) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close))
                    }
                },
                actions = {
                    if (!vm.isNew) {
                        IconButton(onClick = { dialog = EditorDialog.Delete }) { Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.delete_alarm)) }
                    }
                    Button(
                        enabled = vm.canSave,
                        onClick = { if (vm.savingSkipsCues()) dialog = EditorDialog.CuesSkipped else save() },
                        modifier = Modifier.padding(end = 8.dp),
                    ) { Text(stringResource(R.string.save)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            TimeHeader(alarm, vm, onClick = { dialog = EditorDialog.Time })

            OutlinedTextField(
                value = alarm.label,
                onValueChange = { label -> vm.update { it.copy(label = label) } },
                label = { Text(stringResource(R.string.label)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Label, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            DayPicker(alarm.days, onChange = { days -> vm.update { it.copy(days = days, resumeOn = if (days.isEmpty()) null else it.resumeOn) } })

            SwitchItem(Icons.Outlined.NotificationsOff, stringResource(R.string.silent), stringResource(R.string.silent_supporting), alarm.silent) { silent -> vm.update { it.copy(silent = silent) } }
            if (!alarm.silent) RingingSettings(alarm, vm::update)

            if (alarm.repeats) {
                SectionHeader(stringResource(R.string.pause))
                PauseSection(alarm, vm, onSkipSeveral = { dialog = EditorDialog.SkipSeveral }, onSkipUntil = { dialog = EditorDialog.SkipUntil })
            }

            SectionHeader(stringResource(R.string.cues)) {
                TextButton(onClick = { dialog = EditorDialog.EditCue(null) }) {
                    IconText(Icons.Filled.Add, stringResource(R.string.add))
                }
            }
            alarm.cues.sortedWith(compareBy({ it.anchor }, { it.offsetMinutes })).forEach { cue ->
                CueItem(
                    cue = cue,
                    error = if (alarm.cueProblems(cue).isEmpty()) null else stringResource(R.string.dismissal_needs_ringing),
                    onClick = { dialog = EditorDialog.EditCue(cue) },
                    onSend = {
                        vm.sendTest(cue) { failure ->
                            val message = if (failure == null) {
                                resources.getString(R.string.sent_test, cue.name)
                            } else {
                                resources.getString(R.string.not_sent, resources.getString(failure.message))
                            }
                            scope.launch { snackbar.showSnackbar(message) }
                        }
                    },
                )
            }
        }
    }

    when (val current = dialog) {
        EditorDialog.Time -> TimeEntryDialog(
            hour = alarm.hour,
            minute = alarm.minute,
            mode = vm.timeEntry,
            keypad = vm.keypad,
            onDismiss = { dialog = null },
            onConfirm = { hour, minute -> vm.update { it.copy(hour = hour, minute = minute) }; dialog = null },
        )
        EditorDialog.Discard -> ConfirmDialog(stringResource(R.string.discard_title), null, stringResource(R.string.discard), onConfirm = onDone, onDismiss = { dialog = null })
        EditorDialog.Delete -> ConfirmDialog(stringResource(R.string.delete_title), null, stringResource(R.string.delete), onConfirm = { vm.delete(onDone) }, onDismiss = { dialog = null })
        EditorDialog.CuesSkipped -> ConfirmDialog(
            title = stringResource(R.string.no_cues_title),
            text = stringResource(R.string.no_cues_text),
            confirm = stringResource(R.string.save_anyway),
            onConfirm = { dialog = null; save() },
            onDismiss = { dialog = null },
        )
        EditorDialog.SkipSeveral -> SkipSeveralDialog(vm, onDismiss = { dialog = null }, onConfirm = { vm.resumeOn(it); dialog = null })
        EditorDialog.SkipUntil -> SkipUntilDialog(vm, alarm.resumeOn, onDismiss = { dialog = null }, onConfirm = { vm.resumeOn(it); dialog = null })
        is EditorDialog.EditCue -> CueDialog(
            alarm = alarm,
            cue = current.cue,
            knownNames = vm.knownCueNames,
            device = vm.device,
            onDismiss = { dialog = null },
            onSave = { vm.upsertCue(it); dialog = null },
            onDelete = { current.cue?.let(vm::removeCue); dialog = null },
        )
        null -> Unit
    }
}

@Composable
private fun TimeHeader(alarm: Alarm, vm: EditorViewModel, onClick: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            formatTime(context, alarm.hour, alarm.minute),
            fontSize = 72.sp,
            fontWeight = FontWeight.Light,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 24.dp),
        )
        val next = vm.nextOccurrence()
        if (next != null) {
            Text(
                stringResource(R.string.next_occurrence, formatDay(context, next.date)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DayPicker(days: Set<Int>, onChange: (Set<Int>) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        week().forEach { day ->
            val selected = day.value in days
            Surface(
                onClick = { onChange(if (selected) days - day.value else days + day.value) },
                shape = CircleShape,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) { Text(dayInitial(day), style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}

@Composable
private fun RingingSettings(alarm: Alarm, update: ((Alarm) -> Alarm) -> Unit) {
    val context = LocalContext.current
    val ringtonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri = result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        if (uri == null || uri == Settings.System.DEFAULT_ALARM_ALERT_URI) {
            update { it.copy(soundUri = null, soundTitle = null) }
        } else {
            val title = RingtoneManager.getRingtone(context, uri)?.getTitle(context)
            update { it.copy(soundUri = uri.toString(), soundTitle = title) }
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        update { it.copy(soundUri = uri.toString(), soundTitle = displayName(context, uri)) }
    }
    var soundMenu by rememberSaveable { mutableStateOf(false) }

    Box {
        ListItem(
            headlineContent = { Text(stringResource(R.string.sound)) },
            supportingContent = { Text(alarm.soundTitle ?: stringResource(R.string.default_alarm_sound)) },
            leadingContent = { Icon(Icons.Outlined.MusicNote, contentDescription = null) },
            modifier = Modifier.clickable { soundMenu = true },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        )
        // The menu opens from its parent's bounds: this empty one keeps it at the end of the row.
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp)) {
            DropdownMenu(expanded = soundMenu, onDismissRequest = { soundMenu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.default_alarm_sound)) }, leadingIcon = { Icon(Icons.Outlined.Alarm, contentDescription = null) }, onClick = {
                    soundMenu = false
                    update { it.copy(soundUri = null, soundTitle = null) }
                })
                DropdownMenuItem(text = { Text(stringResource(R.string.ringtone)) }, leadingIcon = { Icon(Icons.Outlined.NotificationsActive, contentDescription = null) }, onClick = {
                    soundMenu = false
                    ringtonePicker.launch(
                        Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, alarm.soundUri?.let(Uri::parse) ?: Settings.System.DEFAULT_ALARM_ALERT_URI),
                    )
                })
                DropdownMenuItem(text = { Text(stringResource(R.string.audio_file)) }, leadingIcon = { Icon(Icons.Outlined.AudioFile, contentDescription = null) }, onClick = {
                    soundMenu = false
                    filePicker.launch(arrayOf("audio/*"))
                })
            }
        }
    }
    SwitchItem(Icons.Outlined.Vibration, stringResource(R.string.vibrate), null, alarm.vibrate) { vibrate -> update { it.copy(vibrate = vibrate) } }
    val off = stringResource(R.string.off)
    val minutes = stringResource(R.string.minutes_unit)
    val minutePresets = listOf(1, 5, 10, 15, 20, 30)
    ChoiceItems(
        listOf(
            Choice(
                icon = Icons.AutoMirrored.Outlined.VolumeUp,
                title = stringResource(R.string.fade_in),
                value = alarm.fadeInSeconds,
                presets = listOf(0, 10, 30, 60, 120, 300),
                format = { if (it == 0) off else formatSeconds(context, it) },
                onChange = { seconds -> update { it.copy(fadeInSeconds = seconds) } },
            ),
            Choice(
                icon = Icons.Outlined.Snooze,
                title = stringResource(R.string.snooze_length),
                value = alarm.snoozeMinutes,
                presets = minutePresets,
                format = { formatDuration(context, it) },
                unit = minutes,
                onChange = { length -> update { it.copy(snoozeMinutes = length) } },
            ),
            Choice(
                icon = Icons.Outlined.Timelapse,
                title = stringResource(R.string.ring_for),
                value = alarm.ringMinutes,
                presets = minutePresets,
                format = { formatDuration(context, it) },
                unit = minutes,
                onChange = { length -> update { it.copy(ringMinutes = length) } },
            ),
        ),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PauseSection(alarm: Alarm, vm: EditorViewModel, onSkipSeveral: () -> Unit, onSkipUntil: () -> Unit) {
    val context = LocalContext.current
    if (alarm.resumeOn != null && alarm.resumeOn > LocalDate.now()) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.skipped)) },
            supportingContent = { NextAlarmText(vm.nextOccurrence()) },
            leadingContent = { Icon(Icons.Outlined.EventBusy, contentDescription = null) },
            trailingContent = { TextButton(onClick = { vm.resumeOn(null) }) { Text(stringResource(R.string.cancel_skip)) } },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        )
    }
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(onClick = { vm.resumeOn(vm.resumeAfterSkipping(1)) }) { IconText(Icons.Filled.SkipNext, stringResource(R.string.skip_next)) }
        OutlinedButton(onClick = onSkipSeveral) { IconText(Icons.Filled.FastForward, stringResource(R.string.skip_several)) }
        OutlinedButton(onClick = onSkipUntil) { IconText(Icons.Outlined.Event, stringResource(R.string.skip_until)) }
    }
}

/** States the day of the next alarm, with its date so the last skipped day is unambiguous. */
@Composable
private fun NextAlarmText(next: Occurrence?, modifier: Modifier = Modifier) {
    if (next == null) return
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val date = next.date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale))
    val day = formatDay(context, next.date)
    val shown = if (day.any(Char::isDigit)) date else "$day, $date"
    Text(stringResource(R.string.next_alarm, shown), modifier = modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CueItem(cue: Cue, error: String?, onClick: () -> Unit, onSend: () -> Unit) {
    val context = LocalContext.current
    val offset = when {
        cue.offsetMinutes == 0 && cue.anchor == Anchor.ALARM_TIME -> stringResource(R.string.cue_at_alarm_time)
        cue.offsetMinutes == 0 -> stringResource(R.string.cue_at_dismissal)
        cue.anchor == Anchor.DISMISSAL -> stringResource(R.string.cue_after_dismissal, formatDuration(context, cue.offsetMinutes))
        cue.offsetMinutes < 0 -> stringResource(R.string.cue_before_alarm_time, formatDuration(context, -cue.offsetMinutes))
        else -> stringResource(R.string.cue_after_alarm_time, formatDuration(context, cue.offsetMinutes))
    }
    ListItem(
        headlineContent = { Text(cue.name) },
        supportingContent = {
            Text(
                error ?: stringResource(R.string.cue_summary, offset, formatDuration(context, cue.retryWindowMinutes)),
                color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        leadingContent = { Icon(Icons.Outlined.Sensors, contentDescription = null) },
        trailingContent = {
            IconButton(onClick = onSend) { Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = stringResource(R.string.send_now)) }
        },
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

@Composable
private fun SectionHeader(title: String, action: @Composable () -> Unit = {}) {
    HorizontalDivider(Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp).height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        action()
    }
}

@Composable
private fun SwitchItem(icon: ImageVector, title: String, supporting: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = supporting?.let { { Text(it) } },
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
        modifier = Modifier.clickable { onChange(!checked) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

/** A number picked among presets. With a [unit], chips show bare numbers next to it. */
private class Choice(
    val icon: ImageVector,
    val title: String,
    val value: Int,
    presets: List<Int>,
    val format: (Int) -> String,
    val unit: String? = null,
    val onChange: (Int) -> Unit,
) {
    val options = if (value in presets) presets else (presets + value).sorted()

    fun chipLabel(option: Int) = if (unit == null) format(option) else option.toString()
}

private val ChipSpacing = 6.dp
private val ChipPadding = 4.dp
private val MinChipWidth = 44.dp

/** Shows every option as a chip when all the choices have room for it, and opens menus otherwise. */
@Composable
private fun ChoiceItems(choices: List<Choice>) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val rowWidth = maxWidth - 32.dp
        val chipsFit = with(LocalDensity.current) {
            choices.all { choice ->
                val chipWidth = (rowWidth - ChipSpacing * (choice.options.size - 1)) / choice.options.size
                val labelWidth = choice.options.maxOf { measurer.measure(choice.chipLabel(it), style, maxLines = 1).size.width }.toDp()
                chipWidth >= maxOf(labelWidth + ChipPadding * 2, MinChipWidth)
            }
        }
        Column {
            choices.forEach { if (chipsFit) ChipsChoiceItem(it) else MenuChoiceItem(it) }
        }
    }
}

@Composable
private fun ChipsChoiceItem(choice: Choice) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(choice.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(choice.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            if (choice.unit != null) {
                Text(choice.unit, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(ChipSpacing)) {
            choice.options.forEach { option ->
                val selected = option == choice.value
                val description = choice.format(option)
                Surface(
                    selected = selected,
                    onClick = { choice.onChange(option) },
                    shape = MaterialTheme.shapes.small,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f).heightIn(min = 40.dp).semantics {
                        role = Role.RadioButton
                        contentDescription = description
                    },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(choice.chipLabel(option), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuChoiceItem(choice: Choice) {
    var open by rememberSaveable { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(choice.title) },
        leadingContent = { Icon(choice.icon, contentDescription = null) },
        trailingContent = {
            Box {
                Text(choice.format(choice.value), style = MaterialTheme.typography.bodyLarge)
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    choice.options.forEach { option ->
                        val selected = option == choice.value
                        DropdownMenuItem(
                            text = { Text(choice.format(option)) },
                            leadingIcon = { if (selected) Icon(Icons.Filled.Check, contentDescription = null) else Spacer(Modifier.size(24.dp)) },
                            onClick = { choice.onChange(option); open = false },
                            modifier = Modifier.semantics { this.selected = selected },
                        )
                    }
                }
            }
        },
        modifier = Modifier.clickable { open = true },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

@Composable
private fun ConfirmDialog(title: String, text: String?, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = text?.let { { Text(it) } },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun SkipSeveralDialog(vm: EditorViewModel, onDismiss: () -> Unit, onConfirm: (LocalDate?) -> Unit) {
    var count by rememberSaveable { mutableStateOf("2") }
    val resumeOn = count.toIntOrNull()?.takeIf { it in 1..99 }?.let(vm::resumeAfterSkipping)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.skip_several_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = count,
                    onValueChange = { count = it.filter(Char::isDigit).take(2) },
                    label = { Text(stringResource(R.string.skip_count)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (resumeOn != null) NextAlarmText(vm.nextOccurrence(resumeOn))
            }
        },
        confirmButton = { TextButton(enabled = resumeOn != null, onClick = { onConfirm(resumeOn) }) { Text(stringResource(R.string.skip)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Skips every occurrence up to and including the picked day. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SkipUntilDialog(vm: EditorViewModel, current: LocalDate?, onDismiss: () -> Unit, onConfirm: (LocalDate) -> Unit) {
    val today = LocalDate.now()
    val initial = current?.minusDays(1)?.takeIf { it >= today } ?: today
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcDate(utcTimeMillis) >= today
            override fun isSelectableYear(year: Int) = year >= today.year
        },
    )
    val resumeOn = state.selectedDateMillis?.let { utcDate(it).plusDays(1) }
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(enabled = resumeOn != null, onClick = { resumeOn?.let(onConfirm) }) { Text(stringResource(R.string.skip)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) {
        val formatter = remember { DatePickerDefaults.dateFormatter() }
        DatePicker(
            state,
            dateFormatter = formatter,
            title = { Text(stringResource(R.string.skip_until_title), modifier = Modifier.padding(start = 24.dp, top = 16.dp)) },
            headline = {
                Column(Modifier.padding(start = 24.dp, end = 12.dp, bottom = 12.dp)) {
                    DatePickerDefaults.DatePickerHeadline(state.selectedDateMillis, state.displayMode, formatter)
                    if (resumeOn != null) NextAlarmText(vm.nextOccurrence(resumeOn))
                }
            },
        )
    }
}

private fun utcDate(utcMillis: Long): LocalDate = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()

private fun displayName(context: Context, uri: Uri): String? =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
