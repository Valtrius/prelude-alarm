package com.preludealarm.android.ui.editor

import android.content.Context
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.preludealarm.android.R
import com.preludealarm.android.app
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Occurrence
import com.preludealarm.android.ui.ConfirmDialog
import com.preludealarm.android.ui.DateDialog
import com.preludealarm.android.ui.NameDialog
import com.preludealarm.android.ui.ResumeDateDialog
import com.preludealarm.android.ui.dayInitial
import com.preludealarm.android.ui.dayName
import com.preludealarm.android.ui.formatDay
import com.preludealarm.android.ui.formatTime
import com.preludealarm.android.ui.rememberCurrentTime
import com.preludealarm.android.ui.ringsIn
import com.preludealarm.android.ui.showRingsIn
import com.preludealarm.android.ui.week
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmEditorScreen(alarmId: Long, onDone: () -> Unit) {
    val context = LocalContext.current
    val vm: EditorViewModel = viewModel(key = "editor-$alarmId") { EditorViewModel(context.app, alarmId, createSavedStateHandle()) }
    val alarm = vm.draft
    var dialog by vm::dialog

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
                    if (!vm.isNew) MoreMenu(onDuplicate = vm::duplicate, onDelete = { dialog = EditorDialog.Delete })
                    Button(
                        enabled = vm.canSave,
                        onClick = { if (vm.preview.skipsCues) dialog = EditorDialog.CuesSkipped else save() },
                        modifier = Modifier.padding(end = 8.dp),
                    ) { Text(stringResource(R.string.save)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            Header(alarm, vm, onTime = { dialog = EditorDialog.Time }, onLabel = { dialog = EditorDialog.Label }, onDate = { dialog = EditorDialog.RingDate })
            DayPicker(alarm.days, onChange = { days -> vm.update { it.copy(days = days, date = null) } })

            CueTimeline(
                alarm = alarm,
                ringingOpen = vm.isNew,
                onCue = { dialog = EditorDialog.EditCue(it) },
                onAdd = { dialog = EditorDialog.EditCue(null) },
                onAddEarlyRing = vm::addEarlyRing,
                update = vm::update,
            )

            if (alarm.repeats) {
                HorizontalDivider(Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
                val changedTime = vm.preview.changedTime
                if (changedTime != null) ChangedTimeItem(vm.preview.next, onChange = { dialog = EditorDialog.NextTime }, onRestore = { vm.changeNextTime(alarm.time) })
                NextOccurrencesItem(vm, onChangeTime = { dialog = EditorDialog.NextTime }, onSkipSeveral = { dialog = EditorDialog.SkipSeveral }, onSkipUntil = { dialog = EditorDialog.SkipUntil })
            }
        }
    }

    when (val current = dialog) {
        EditorDialog.Time -> TimeEntryDialog(
            time = alarm.time,
            mode = vm.timeEntry,
            keypad = vm.keypad,
            onDismiss = { dialog = null },
            onConfirm = { time -> vm.update { it.copy(hour = time.hour, minute = time.minute) }; dialog = null },
        )
        EditorDialog.NextTime -> TimeEntryDialog(
            time = vm.preview.changedTime ?: alarm.time,
            mode = vm.timeEntry,
            keypad = vm.keypad,
            onDismiss = { dialog = null },
            onConfirm = { vm.changeNextTime(it); dialog = null },
            title = vm.preview.next?.let { stringResource(R.string.only_on, formatDay(context, it.date)) },
            accepts = { vm.preview.canRingNextAt(it) },
        )
        EditorDialog.RingDate -> {
            val today = LocalDate.now()
            DateDialog(
                title = stringResource(R.string.ring_on),
                confirm = stringResource(R.string.ok),
                initial = vm.preview.next?.date ?: today,
                earliest = vm.preview.earliestDate ?: today,
                onDismiss = { dialog = null },
                onConfirm = { date -> vm.update { it.copy(date = date) }; dialog = null },
            ) { date ->
                val occurrence = vm.preview.nextIfDated(date)
                if (occurrence != null && !alarm.silent) {
                    Text(ringsIn(context, occurrence.alarmTime, rememberCurrentTime()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        EditorDialog.Label -> NameDialog(
            title = stringResource(R.string.label),
            name = alarm.label,
            onDismiss = { dialog = null },
            onConfirm = { label -> vm.update { it.copy(label = label) }; dialog = null },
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
        EditorDialog.SkipUntil -> ResumeDateDialog(
            title = stringResource(R.string.skip_until_title),
            confirm = stringResource(R.string.skip),
            current = vm.preview.resumeOn,
            onDismiss = { dialog = null },
            onConfirm = { vm.resumeOn(it); dialog = null },
        ) { resumeOn -> NextAlarmText(vm.preview.nextIfPaused(resumeOn)) }
        is EditorDialog.EditCue -> CueSheet(
            alarm = alarm,
            cue = current.cue,
            knownNames = vm.knownCueNames,
            device = vm.device,
            onDismiss = { dialog = null },
            onSave = { vm.upsertCue(it); dialog = null },
            onDelete = { current.cue?.let(vm::removeCue); dialog = null },
            onSendTest = vm::sendTest,
        )
        null -> Unit
    }
}

@Composable
private fun MoreMenu(onDuplicate: () -> Unit, onDelete: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more_options)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MenuItem(Icons.Outlined.ContentCopy, R.string.duplicate) { open = false; onDuplicate() }
            MenuItem(Icons.Outlined.Delete, R.string.delete) { open = false; onDelete() }
        }
    }
}

@Composable
private fun Header(alarm: Alarm, vm: EditorViewModel, onTime: () -> Unit, onLabel: () -> Unit, onDate: () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            formatTime(context, alarm.hour, alarm.minute),
            fontSize = 72.sp,
            fontWeight = FontWeight.Light,
            color = colors.onSurface,
            modifier = Modifier.clickable(onClick = onTime).padding(horizontal = 24.dp),
        )
        Row(
            Modifier.padding(horizontal = 16.dp).clip(CircleShape).clickable(onClick = onLabel).heightIn(min = 48.dp).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                alarm.label.ifBlank { stringResource(R.string.label) },
                style = MaterialTheme.typography.titleMedium,
                color = if (alarm.label.isBlank()) colors.onSurfaceVariant else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.onSurfaceVariant)
        }
        val next = vm.preview.next
        // As tall for a day to choose as for one that follows from the repeat days.
        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
            when {
                next == null -> Unit
                !alarm.repeats -> AssistChip(
                    onClick = onDate,
                    label = { Text(formatDay(context, next.date)) },
                    leadingIcon = { Icon(Icons.Outlined.Event, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
                    colors = AssistChipDefaults.assistChipColors(leadingIconContentColor = colors.onSurfaceVariant),
                )
                else -> Text(
                    stringResource(R.string.next_occurrence, if (vm.preview.changedTime != null) formatMoment(context, next) else formatDay(context, next.date)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DayPicker(days: Set<Int>, onChange: (Set<Int>) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        week().forEach { day ->
            val selected = day.value in days
            val name = dayName(day)
            Surface(
                checked = selected,
                onCheckedChange = { onChange(if (it) days + day.value else days - day.value) },
                shape = CircleShape,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(42.dp).semantics {
                    role = Role.Checkbox
                    contentDescription = name
                },
            ) {
                Box(contentAlignment = Alignment.Center) { Text(dayInitial(day), style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}

private fun formatMoment(context: Context, occurrence: Occurrence): String =
    context.getString(R.string.day_at_time, formatDay(context, occurrence.date), formatTime(context, occurrence.alarmTime))

/** Tells that the next occurrence is not at the usual time. */
@Composable
private fun ChangedTimeItem(next: Occurrence?, onChange: () -> Unit, onRestore: () -> Unit) {
    if (next == null) return
    ListItem(
        supportingContent = { Text(formatMoment(LocalContext.current, next), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        leadingContent = { Icon(Icons.Outlined.Schedule, contentDescription = null) },
        trailingContent = { TextButton(onClick = onRestore) { Text(stringResource(R.string.restore)) } },
        modifier = Modifier.clickable(onClick = onChange),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Text(stringResource(R.string.time_changed))
    }
}

/** Opens the ways to change the time of the next occurrence or to skip some, and tells about the ones already skipped. */
@Composable
private fun NextOccurrencesItem(vm: EditorViewModel, onChangeTime: () -> Unit, onSkipSeveral: () -> Unit, onSkipUntil: () -> Unit) {
    val skipping = vm.preview.resumeOn?.let { it > LocalDate.now() } == true
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        ListItem(
            supportingContent = if (skipping) ({ NextAlarmText(vm.preview.next) }) else null,
            leadingContent = { Icon(if (skipping) Icons.Outlined.EventBusy else Icons.Outlined.EditCalendar, contentDescription = null) },
            trailingContent = if (skipping) ({ TextButton(onClick = { vm.resumeOn(null) }) { Text(stringResource(R.string.resume)) } }) else null,
            modifier = Modifier.clickable { open = true },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Text(stringResource(if (skipping) R.string.skipped else R.string.next_occurrences))
        }
        // The menu opens from its parent's bounds: this empty one lines it up with the text.
        Box(Modifier.align(Alignment.BottomStart).padding(start = 52.dp)) {
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                MenuItem(Icons.Outlined.Schedule, R.string.change_next_time) { open = false; onChangeTime() }
                MenuItem(Icons.Filled.SkipNext, R.string.skip_next) { open = false; vm.resumeOn(vm.preview.resumeAfterSkipping(1)) }
                MenuItem(Icons.Filled.FastForward, R.string.skip_several) { open = false; onSkipSeveral() }
                MenuItem(Icons.Outlined.Event, R.string.skip_until) { open = false; onSkipUntil() }
            }
        }
    }
}

@Composable
private fun MenuItem(icon: ImageVector, @StringRes text: Int, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(stringResource(text)) }, leadingIcon = { Icon(icon, contentDescription = null) }, onClick = onClick)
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
private fun SkipSeveralDialog(vm: EditorViewModel, onDismiss: () -> Unit, onConfirm: (LocalDate?) -> Unit) {
    var count by rememberSaveable { mutableStateOf("2") }
    val resumeOn = count.toIntOrNull()?.takeIf { it in 1..99 }?.let { vm.preview.resumeAfterSkipping(it) }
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
                if (resumeOn != null) NextAlarmText(vm.preview.nextIfPaused(resumeOn))
            }
        },
        confirmButton = { TextButton(enabled = resumeOn != null, onClick = { onConfirm(resumeOn) }) { Text(stringResource(R.string.skip)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
