package com.preludealarm.android.ui.alarms

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.preludealarm.android.R
import com.preludealarm.android.app
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Occurrence
import com.preludealarm.android.model.Ring
import com.preludealarm.android.model.RingState
import com.preludealarm.android.ui.UpdateCard
import com.preludealarm.android.ui.formatDay
import com.preludealarm.android.ui.formatDays
import com.preludealarm.android.ui.formatTime
import com.preludealarm.android.ui.rememberCurrentTime
import com.preludealarm.android.ui.ringsIn
import com.preludealarm.android.ui.showRingsIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import android.content.Context
import androidx.compose.material.icons.outlined.AlarmOff
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.SensorsOff
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.ui.graphics.vector.ImageVector
import com.preludealarm.android.ui.IconText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmListScreen(onEdit: (Long) -> Unit, onSettings: () -> Unit, onLog: () -> Unit) {
    val context = LocalContext.current
    val app = context.app
    val state by app.scheduler.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val alarms = state.alarms.sortedWith(compareBy({ it.hour }, { it.minute }))

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.alarms))
                        state.nextRingAt?.let { NextRing(it) }
                    }
                },
                actions = {
                    IconButton(onClick = onLog) { Icon(Icons.AutoMirrored.Outlined.ReceiptLong, contentDescription = stringResource(R.string.publish_log)) }
                    IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings)) }
                },
            )
        },
        floatingActionButton = {
            if (alarms.isNotEmpty()) {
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
                    needsBroker = alarms.any { it.cues.isNotEmpty() },
                    needsSound = alarms.any { it.enabled && !it.silent },
                    onSettings = onSettings,
                )
            }
            items(alarms, key = { it.id }) { alarm ->
                AlarmCard(
                    alarm = alarm,
                    occurrence = state.occurrence(alarm.id),
                    ring = state.ring(alarm.id),
                    onClick = { onEdit(alarm.id) },
                    onToggle = { enabled ->
                        scope.launch {
                            app.scheduler.setEnabled(alarm.id, enabled)
                            if (enabled) showRingsIn(context, alarm.id)
                        }
                    },
                    onDismiss = { scope.launch { app.scheduler.dismiss(alarm.id) } },
                )
            }
        }
    }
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
        SetupCard(needsBroker = needsBroker, needsSound = needsSound, onSettings = onSettings)
    }
}

@Composable
private fun AlarmCard(alarm: Alarm, occurrence: Occurrence?, ring: Ring?, onClick: () -> Unit, onToggle: (Boolean) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val active = alarm.enabled
    val content = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (active) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Row(Modifier.padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        formatTime(context, alarm.hour, alarm.minute),
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Light,
                        color = content,
                    )
                    if (alarm.silent) {
                        Spacer(Modifier.width(10.dp))
                        Icon(Icons.Outlined.NotificationsOff, contentDescription = stringResource(R.string.silent), tint = content, modifier = Modifier.size(20.dp))
                    }
                }
                val summary = listOfNotNull(alarm.label.ifBlank { null }, formatDays(context, alarm.days)).joinToString(" · ")
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = content)
                val status = status(alarm, occurrence, ring, context)
                if (status != null || alarm.cues.isNotEmpty()) {
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (alarm.cues.isNotEmpty()) {
                            Icon(Icons.Outlined.Sensors, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                pluralStringResource(R.plurals.cue_count, alarm.cues.size, alarm.cues.size),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (status != null) Spacer(Modifier.width(12.dp))
                        }
                        if (status != null) {
                            Icon(status.icon, contentDescription = null, tint = status.color, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(status.text, style = MaterialTheme.typography.labelMedium, color = status.color)
                        }
                    }
                }
            }
            Switch(checked = alarm.enabled, onCheckedChange = onToggle)
        }
        if (ring?.state == RingState.SNOOZED) {
            FilledTonalButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                IconText(Icons.Outlined.AlarmOff, stringResource(R.string.dismiss))
            }
        }
    }
}

private class Status(val icon: ImageVector, val text: String, val color: Color)

@Composable
private fun status(alarm: Alarm, occurrence: Occurrence?, ring: Ring?, context: Context): Status? {
    val today = LocalDate.now()
    val colors = MaterialTheme.colorScheme
    return when {
        ring?.state == RingState.RINGING -> Status(Icons.Outlined.NotificationsActive, stringResource(R.string.status_ringing), colors.primary)
        ring?.state == RingState.SNOOZED -> Status(Icons.Outlined.Snooze, stringResource(R.string.status_snoozed, formatTime(context, ring.at)), colors.primary)
        !alarm.enabled -> null
        alarm.resumeOn != null && alarm.resumeOn > today && occurrence != null ->
            Status(Icons.Outlined.EventBusy, stringResource(R.string.status_skipped, formatDay(context, occurrence.date, today)), colors.onSurfaceVariant)
        occurrence != null && !occurrence.cuesEnabled && alarm.cues.isNotEmpty() -> Status(Icons.Outlined.SensorsOff, stringResource(R.string.status_no_cues), colors.error)
        occurrence != null && occurrence.date != today -> Status(Icons.Outlined.Event, formatDay(context, occurrence.date, today), colors.onSurfaceVariant)
        else -> null
    }
}
