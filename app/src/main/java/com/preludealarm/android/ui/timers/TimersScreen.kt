package com.preludealarm.android.ui.timers

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.preludealarm.android.R
import com.preludealarm.android.app
import com.preludealarm.android.timer.Timer
import com.preludealarm.android.timer.TimerPhase
import com.preludealarm.android.timer.Timers
import com.preludealarm.android.ui.formatRemaining
import com.preludealarm.android.ui.formatSeconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimersScreen(onSettings: () -> Unit) {
    val app = LocalContext.current.app
    val state by app.timers.state.collectAsStateWithLifecycle()
    val settings by app.settings.state.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    var renamed by rememberSaveable { mutableStateOf<Long?>(null) }

    if (state.timers.isEmpty() || adding) {
        val close = { adding = false }
        BackHandler(state.timers.isNotEmpty(), close)
        TimerSetupScreen(
            pinned = state.pinned,
            recents = state.recents,
            keypad = settings.keypad,
            onStart = { duration, label ->
                app.scope.launch { app.timers.start(duration, label) }
                adding = false
            },
            onPin = { app.scope.launch { app.timers.pin(it) } },
            onUnpin = { app.scope.launch { app.timers.unpin(it) } },
            onClose = if (state.timers.isEmpty()) null else close,
            onSettings = onSettings,
        )
        return
    }

    val now = rememberTimeSinceBoot(ticking = state.timers.any { it.phase != TimerPhase.PAUSED })
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.timer)) }, actions = { SettingsAction(onSettings) })
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.new_timer)) }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(state.timers, key = { it.id }) { timer ->
                TimerCard(timer, now, app.timers, app.scope, onRename = { renamed = timer.id }, modifier = Modifier.animateItem())
            }
        }
    }

    state.timers.firstOrNull { it.id == renamed }?.let { timer ->
        NameDialog(
            name = timer.label,
            onDismiss = { renamed = null },
            onConfirm = { name ->
                app.scope.launch { app.timers.rename(timer.id, name) }
                renamed = null
            },
        )
    }
}

@Composable
internal fun SettingsAction(onSettings: () -> Unit) {
    IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings)) }
}

@Composable
private fun TimerCard(timer: Timer, now: Long, timers: Timers, scope: CoroutineScope, onRename: () -> Unit, modifier: Modifier = Modifier) {
    val ended = timer.phase == TimerPhase.RINGING || timer.phase == TimerPhase.FINISHED
    val remaining = timer.remaining(now)
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (ended) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
    ) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                TimerName(timer, onRename)
            }
            if (!ended) {
                IconButton(onClick = { scope.launch { timers.remove(timer.id) } }) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.delete_timer))
                }
            }
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                formatRemaining(remaining),
                fontSize = 56.sp,
                fontWeight = FontWeight.Light,
                color = if (timer.phase == TimerPhase.PAUSED) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            if (!ended) {
                LinearProgressIndicator(
                    progress = { (remaining.toFloat() / timer.length).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    drawStopIndicator = {},
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val paused = timer.phase == TimerPhase.PAUSED
                FilledTonalButton(
                    onClick = { scope.launch { if (paused) timers.reset(timer.id) else timers.addMinute(timer.id) } },
                    modifier = Modifier.weight(1f),
                    colors = if (ended) {
                        ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)
                    } else {
                        ButtonDefaults.filledTonalButtonColors()
                    },
                ) { Text(stringResource(if (paused) R.string.reset else R.string.add_minute)) }
                Button(
                    onClick = {
                        scope.launch {
                            when (timer.phase) {
                                TimerPhase.RUNNING -> timers.pause(timer.id)
                                TimerPhase.PAUSED -> timers.resume(timer.id)
                                TimerPhase.RINGING, TimerPhase.FINISHED -> timers.remove(timer.id)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    val action = when (timer.phase) {
                        TimerPhase.RUNNING -> R.string.pause
                        TimerPhase.PAUSED -> R.string.resume
                        TimerPhase.RINGING, TimerPhase.FINISHED -> R.string.stop
                    }
                    Text(stringResource(action))
                }
            }
        }
    }
}

@Composable
private fun TimerName(timer: Timer, onRename: () -> Unit) {
    val duration = formatSeconds(LocalContext.current, (timer.duration / 1000).toInt())
    Row(
        Modifier.clickable(onClickLabel = stringResource(R.string.rename), onClick = onRename).heightIn(min = 48.dp).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (timer.label.isBlank()) duration else "${timer.label} · $duration",
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NameDialog(name: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(name) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onConfirm(text.trim()) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text.trim()) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Time since boot, refreshed while [ticking] and visible. */
@Composable
fun rememberTimeSinceBoot(ticking: Boolean): Long {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(ticking, lifecycle) {
        if (ticking) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    now = SystemClock.elapsedRealtime()
                    delay(REFRESH_MILLIS)
                }
            }
        }
    }
    return now
}

private const val REFRESH_MILLIS = 100L
