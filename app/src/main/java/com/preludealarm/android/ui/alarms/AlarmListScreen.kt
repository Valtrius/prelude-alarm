package com.preludealarm.android.ui.alarms

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.outlined.AlarmOn
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.preludealarm.android.R
import com.preludealarm.android.app
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Occurrence
import com.preludealarm.android.model.earlyRingTime
import com.preludealarm.android.schedule.Condition
import com.preludealarm.android.schedule.Condition.Action
import com.preludealarm.android.schedule.Condition.Mode
import com.preludealarm.android.schedule.Condition.Status
import com.preludealarm.android.schedule.PauseOfAll
import com.preludealarm.android.schedule.earlyDismissal
import com.preludealarm.android.schedule.overview
import com.preludealarm.android.ui.SetupCard
import com.preludealarm.android.ui.UpdateCard
import com.preludealarm.android.ui.formatDay
import com.preludealarm.android.ui.formatDays
import com.preludealarm.android.ui.formatTime
import com.preludealarm.android.ui.rememberCurrentTime
import com.preludealarm.android.ui.rememberSetupSteps
import com.preludealarm.android.ui.ringsIn
import com.preludealarm.android.ui.showRingsIn
import com.preludealarm.android.ui.summarizeCues
import kotlinx.coroutines.launch
import android.content.Context
import androidx.compose.material.icons.outlined.AlarmOff
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.SensorsOff
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.ui.graphics.vector.ImageVector
import com.preludealarm.android.ui.ConfirmDialog
import com.preludealarm.android.ui.IconText
import com.preludealarm.android.ui.ResumeDateDialog
import com.preludealarm.android.ui.formatDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmListScreen(onEdit: (Long) -> Unit, onSettings: () -> Unit, onLog: () -> Unit) {
    val context = LocalContext.current
    val app = context.app
    val state by app.scheduler.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val now = rememberCurrentTime()
    val planner = app.scheduler.planner()
    val overview = planner.overview(state, now)
    val alarms = overview.alarms
    val snackbar = remember { SnackbarHostState() }
    val turnedOff = stringResource(R.string.alarm_turned_off)
    val onlyNext = stringResource(R.string.only_next)

    suspend fun toggle(alarm: Alarm, enabled: Boolean) {
        snackbar.currentSnackbarData?.dismiss()
        if (enabled) {
            app.scheduler.setEnabled(listOf(alarm.id), enabled = true)
            return showRingsIn(context, alarm.id)
        }
        val off = app.scheduler.turnOff(alarm.id) ?: return
        val answer = snackbar.showSnackbar(turnedOff, onlyNext, duration = SnackbarDuration.Long)
        if (answer == SnackbarResult.ActionPerformed) app.scheduler.skipNextInstead(off)
    }

    var dismissing by rememberSaveable { mutableStateOf<Long?>(null) }
    var pausing by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable { mutableStateOf(emptySet<Long>()) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val selection = alarms.filter { it.alarm.id in selectedIds }
    val selecting = selection.isNotEmpty()
    BackHandler(enabled = selecting) { selectedIds = emptySet() }

    Scaffold(
        topBar = {
            if (selecting) {
                SelectionBar(
                    selection = selection,
                    onClose = { selectedIds = emptySet() },
                    onSelectAll = { selectedIds = alarms.mapTo(mutableSetOf()) { it.alarm.id } },
                    onEnable = { enabled ->
                        val changed = selection.filter { (it.mode != Mode.OFF) != enabled }.map { it.alarm.id }
                        selectedIds = emptySet()
                        scope.launch { app.scheduler.setEnabled(changed, enabled) }
                    },
                    onDelete = { deleting = true },
                )
                return@Scaffold
            }
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.alarms))
                        state.nextRingAt?.let { NextRing(it) }
                    }
                },
                actions = {
                    if (overview.canPauseAll) {
                        IconButton(onClick = { pausing = true }) { Icon(Icons.Outlined.EventBusy, contentDescription = stringResource(R.string.pause_all)) }
                    }
                    IconButton(onClick = onLog) { Icon(Icons.AutoMirrored.Outlined.ReceiptLong, contentDescription = stringResource(R.string.publish_log)) }
                    IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (alarms.isNotEmpty() && !selecting) {
                FloatingActionButton(onClick = { onEdit(0) }) { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.new_alarm)) }
            }
        },
    ) { padding ->
        if (alarms.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp, vertical = 4.dp)) {
                Notices(needsBroker = false, needsSound = false, onSettings = onSettings)
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Button(onClick = { onEdit(0) }, contentPadding = PaddingValues(horizontal = 28.dp, vertical = 16.dp)) {
                        IconText(Icons.Filled.Add, stringResource(R.string.new_alarm), MaterialTheme.typography.titleMedium)
                    }
                }
            }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Notices(
                    needsBroker = alarms.any { it.alarm.cues.isNotEmpty() },
                    needsSound = alarms.any { it.mode != Mode.OFF && !it.alarm.silent },
                    onSettings = onSettings,
                )
            }
            if (overview.pause != null) {
                item { PauseCard(overview.pause, onResume = { scope.launch { app.scheduler.resumeAll() } }) }
            }
            items(alarms, key = { it.alarm.id }) { condition ->
                val alarm = condition.alarm
                AlarmCard(
                    condition = condition,
                    selected = if (selecting) alarm.id in selectedIds else null,
                    onSelect = { selected -> selectedIds = if (selected) selectedIds + alarm.id else selectedIds - alarm.id },
                    onClick = { onEdit(alarm.id) },
                    onToggle = { enabled -> scope.launch { toggle(alarm, enabled) } },
                    onAction = { action ->
                        when (action) {
                            Action.DISMISS -> scope.launch { app.scheduler.dismiss(alarm.id) }
                            Action.CONFIRM_UP -> scope.launch { app.scheduler.confirmUp() }
                            Action.DISMISS_EARLY -> dismissing = alarm.id
                        }
                    },
                )
            }
        }
    }

    if (deleting && selecting) {
        ConfirmDialog(
            title = pluralStringResource(R.plurals.delete_selected_title, selection.size, selection.size),
            text = null,
            confirm = stringResource(R.string.delete),
            onConfirm = {
                deleting = false
                selectedIds = emptySet()
                scope.launch { app.scheduler.delete(selection.map { it.alarm.id }) }
            },
            onDismiss = { deleting = false },
        )
    }

    if (pausing) {
        ResumeDateDialog(
            title = stringResource(R.string.pause_until_title),
            confirm = stringResource(R.string.pause_confirm),
            current = null,
            onDismiss = { pausing = false },
            onConfirm = { date ->
                pausing = false
                scope.launch { app.scheduler.pauseAll(date) }
            },
        ) { date -> ResumesText(planner.overview(planner.pauseAll(state, date, now), now).pause?.first) }
    }

    val dismissal = dismissing?.let { planner.earlyDismissal(state, it, now) }
    // Once the alarm rings, so that the sheet does not open again for the following occurrence.
    LaunchedEffect(dismissal == null) { if (dismissal == null) dismissing = null }
    if (dismissal != null) {
        EarlyDismissalSheet(
            dismissal = dismissal,
            onDismiss = { dismissing = null },
            onConfirm = { cancelledCues ->
                val id = dismissing
                dismissing = null
                if (id != null) scope.launch { app.scheduler.dismissEarly(id, cancelledCues) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(selection: List<Condition>, onClose: () -> Unit, onSelectAll: () -> Unit, onEnable: (Boolean) -> Unit, onDelete: () -> Unit) {
    TopAppBar(
        title = { Text(pluralStringResource(R.plurals.selected_count, selection.size, selection.size)) },
        navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close)) } },
        actions = {
            IconButton(onClick = onSelectAll) { Icon(Icons.Outlined.SelectAll, contentDescription = stringResource(R.string.select_all)) }
            if (selection.any { it.mode != Mode.OFF }) {
                IconButton(onClick = { onEnable(false) }) { Icon(Icons.Outlined.AlarmOff, contentDescription = stringResource(R.string.turn_off)) }
            } else {
                IconButton(onClick = { onEnable(true) }) { Icon(Icons.Outlined.AlarmOn, contentDescription = stringResource(R.string.turn_on)) }
            }
            IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.delete)) }
        },
    )
}

@Composable
private fun NextRing(at: Long) {
    Text(
        ringsIn(LocalContext.current, at, rememberCurrentTime()),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Notices(needsBroker: Boolean, needsSound: Boolean, onSettings: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        UpdateCard(includeSkipped = false)
        val steps = rememberSetupSteps(needsSound, needsBroker, needsBattery = true, onSettings)
        if (steps.isNotEmpty()) SetupCard(steps)
    }
}

@Composable
private fun ResumesText(first: Occurrence?) {
    if (first == null) return
    val context = LocalContext.current
    val moment = stringResource(R.string.day_at_time, formatDay(context, first.date), formatTime(context, first.alarmTime))
    Text(stringResource(R.string.status_paused, moment), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun PauseCard(pause: PauseOfAll, onResume: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
            Text(stringResource(R.string.paused_until, formatDate(pause.resumeOn.minusDays(1))), style = MaterialTheme.typography.titleMedium)
            ResumesText(pause.first)
            TextButton(
                onClick = onResume,
                modifier = Modifier.align(Alignment.End),
                colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
            ) { Text(stringResource(R.string.resume_now)) }
        }
    }
}

@Composable
private fun AlarmCard(
    condition: Condition,
    /** Null when no alarm is being selected. */
    selected: Boolean?,
    onSelect: (Boolean) -> Unit,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onAction: (Action) -> Unit,
) {
    val context = LocalContext.current
    // With its early rings and cues, which follow the time it rings at.
    val alarm = condition.alarm.copy(hour = condition.time.hour, minute = condition.time.minute)
    val active = condition.mode == Mode.ON
    val status = condition.status?.let { statusLine(it, context) }
    val content = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    val container = when {
        selected == true -> MaterialTheme.colorScheme.secondaryContainer
        active -> MaterialTheme.colorScheme.surfaceContainerLowest
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val press = if (selected == null) {
        Modifier.combinedClickable(onLongClickLabel = stringResource(R.string.select), onLongClick = { onSelect(true) }, onClick = onClick)
    } else {
        Modifier.toggleable(selected, role = Role.Checkbox, onValueChange = onSelect)
    }
    Card(
        modifier = Modifier.fillMaxWidth().clip(CardDefaults.shape).then(press),
        colors = CardDefaults.cardColors(containerColor = container),
    ) {
        Row(Modifier.padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                FlowRow(itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(
                        formatTime(context, alarm.hour, alarm.minute),
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Light,
                        color = content,
                        modifier = Modifier.alignByBaseline().padding(end = 10.dp),
                    )
                    alarm.activeEarlyRings.firstOrNull()?.let(alarm::earlyRingTime)?.let { first ->
                        Text(
                            stringResource(R.string.rings_from, formatTime(context, first.hour, first.minute)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (active) MaterialTheme.colorScheme.onSurfaceVariant else content,
                            modifier = Modifier.alignByBaseline(),
                        )
                    }
                    if (alarm.silent) {
                        Icon(Icons.Outlined.NotificationsOff, contentDescription = stringResource(R.string.silent), tint = content, modifier = Modifier.size(20.dp))
                    }
                }
                val summary = listOfNotNull(alarm.label.ifBlank { null }, formatDays(context, alarm.days)).joinToString(" · ")
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = content)
                if (status != null) {
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(status.icon, contentDescription = null, tint = status.color, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(status.text, style = MaterialTheme.typography.labelMedium, color = status.color)
                    }
                }
            }
            when {
                selected != null -> Checkbox(checked = selected, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                condition.mode == Mode.PAUSED -> PausedSwitch(status?.text.orEmpty(), onResume = { onToggle(true) })
                else -> Switch(checked = active, onCheckedChange = onToggle)
            }
        }
        val cues = summarizeCues(context, alarm)
        if (cues != null || alarm.activeEarlyRings.isNotEmpty()) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CueStrip(alarm, active, background = container)
                if (cues != null) Text(cues, style = MaterialTheme.typography.labelMedium, color = content)
            }
        }
        when (val action = condition.action) {
            Action.DISMISS -> CardButton(Icons.Outlined.AlarmOff, stringResource(R.string.dismiss), enabled = selected == null) { onAction(action) }
            Action.CONFIRM_UP, Action.DISMISS_EARLY -> CardButton(Icons.Outlined.WbSunny, stringResource(R.string.im_up), enabled = selected == null) { onAction(action) }
            null -> Unit
        }
    }
}

/** Still on, but greyed like an alarm that is off: a tap brings the alarm back at once. */
@Composable
private fun PausedSwitch(state: String, onResume: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Switch(
        checked = true,
        onCheckedChange = { onResume() },
        modifier = Modifier.semantics { stateDescription = state },
        thumbContent = { Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) },
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.outline,
            checkedTrackColor = colors.surfaceContainerHighest,
            checkedBorderColor = colors.outline,
            checkedIconColor = colors.surfaceContainerHighest,
        ),
    )
}

@Composable
private fun CardButton(icon: ImageVector, text: String, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        IconText(icon, text)
    }
}

private class StatusLine(val icon: ImageVector, val text: String, val color: Color)

@Composable
private fun statusLine(status: Status, context: Context): StatusLine {
    val colors = MaterialTheme.colorScheme
    return when (status) {
        Status.Ringing -> StatusLine(Icons.Outlined.NotificationsActive, stringResource(R.string.status_ringing), colors.primary)
        is Status.Snoozed -> StatusLine(Icons.Outlined.Snooze, stringResource(R.string.status_snoozed, formatTime(context, status.until)), colors.primary)
        is Status.RingsAgain -> StatusLine(Icons.Outlined.WbSunny, stringResource(R.string.rings_again_at, formatTime(context, status.at)), colors.primary)
        is Status.ChecksWakeUp -> StatusLine(Icons.Outlined.WbSunny, stringResource(R.string.wake_up_check_at, formatTime(context, status.at)), colors.primary)
        is Status.Resumes -> StatusLine(Icons.Outlined.EventBusy, stringResource(R.string.status_paused, formatDay(context, status.on)), colors.onSurfaceVariant)
        Status.NoCues -> StatusLine(Icons.Outlined.SensorsOff, stringResource(R.string.status_no_cues), colors.error)
        is Status.Rings -> StatusLine(Icons.Outlined.Event, formatDay(context, status.on), colors.onSurfaceVariant)
        is Status.RingsAtOtherTime -> StatusLine(
            Icons.Outlined.Event,
            stringResource(R.string.only_on_then, formatDay(context, status.on), formatTime(context, status.usual.hour, status.usual.minute)),
            colors.onSurfaceVariant,
        )
    }
}
