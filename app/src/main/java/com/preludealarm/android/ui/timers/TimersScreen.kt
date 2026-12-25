package com.preludealarm.android.ui.timers

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreTime
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Sensors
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.preludealarm.android.R
import com.preludealarm.android.app
import com.preludealarm.android.timer.PinnedTimer
import com.preludealarm.android.timer.RecentTimer
import com.preludealarm.android.timer.Timer
import com.preludealarm.android.timer.TimerPhase
import com.preludealarm.android.timer.Timers
import com.preludealarm.android.ui.IconText
import com.preludealarm.android.ui.NameDialog
import com.preludealarm.android.ui.SettingsAction
import com.preludealarm.android.ui.SetupCard
import com.preludealarm.android.ui.formatDateTime
import com.preludealarm.android.ui.formatRemaining
import com.preludealarm.android.ui.formatTime
import com.preludealarm.android.ui.formatTimerDuration
import com.preludealarm.android.ui.labelAndDuration
import com.preludealarm.android.ui.rememberSetupSteps
import com.preludealarm.android.ui.rememberTimeSinceBoot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimersScreen(onSettings: () -> Unit) {
    val app = LocalContext.current.app
    val state by app.timers.state.collectAsStateWithLifecycle()
    val settings by app.settings.state.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    var renamed by rememberSaveable { mutableStateOf<Long?>(null) }
    var edited by rememberSaveable { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    var lastSeen by rememberSaveable { mutableLongStateOf(state.lastId) }
    LaunchedEffect(state.lastId) {
        if (state.lastId == lastSeen) return@LaunchedEffect
        lastSeen = state.lastId
        // It may have been started from outside the app, and is the one to show.
        adding = false
        edited = null
        // The list keeps its position, which would leave the timer just started above it.
        list.animateScrollToItem(0)
    }

    val empty = state.timers.isEmpty() && state.pinned.isEmpty() && state.recents.isEmpty()
    if (empty || adding) {
        val close = { adding = false }
        BackHandler(!empty, close)
        TimerSetupScreen(
            keypad = settings.keypad,
            onStart = { duration ->
                app.scope.launch { app.timers.start(RecentTimer(duration)) }
                adding = false
            },
            onClose = if (empty) null else close,
            onSettings = onSettings,
        )
        return
    }

    state.pinned.firstOrNull { it.id == edited }?.let { timer ->
        val close = { edited = null }
        BackHandler(onBack = close)
        PinnedTimerScreen(
            timer.asRecent,
            settings,
            knownCueNames = app.cueNames.sorted(),
            onSave = { new ->
                app.scope.launch { app.timers.editPinned(timer.id, new) }
                close()
            },
            onUnpin = {
                app.scope.launch { app.timers.unpin(timer.id) }
                close()
            },
            onSendTest = { tested, onResult ->
                scope.launch { onResult(tested.cue?.let { app.cueDelivery.sendTest(tested.label, it.name) }) }
            },
            onClose = close,
        )
        return
    }

    val pin = { recent: RecentTimer ->
        app.scope.launch { app.timers.pin(recent) }
        Unit
    }
    val unpin = { timer: PinnedTimer ->
        app.scope.launch { app.timers.unpin(timer.id) }
        Unit
    }
    val snackbar = remember { SnackbarHostState() }
    val deleted = stringResource(R.string.timer_deleted)
    val undo = stringResource(R.string.undo)
    val delete = { timer: Timer ->
        app.scope.launch { app.timers.remove(timer.id) }
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val answer = snackbar.showSnackbar(deleted, undo, duration = SnackbarDuration.Long)
            if (answer == SnackbarResult.ActionPerformed) app.scope.launch { app.timers.restore(timer) }
        }
        Unit
    }
    val pinned by rememberUpdatedState(state.pinned)
    val pinnedOrder = remember(list) {
        PinnedOrder(list, scope, saved = { pinned }, save = { order -> app.scope.launch { app.timers.arrangePinned(order) } })
    }
    LaunchedEffect(state.pinned) { pinnedOrder.onSaved() }
    val setupSteps = rememberSetupSteps(needsSound = true, needsBroker = false, needsBattery = false, onSettings)
    val now = rememberTimeSinceBoot(ticking = state.timers.any { it.phase != TimerPhase.PAUSED })
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.timer)) }, actions = { SettingsAction(onSettings) })
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.new_timer)) }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.timers.isNotEmpty() && setupSteps.isNotEmpty()) {
                item(key = "setup") { SetupCard(setupSteps, Modifier.animateItem()) }
            }
            items(state.timers, key = { it.id }) { timer ->
                val source = state.pinnedOf(timer)
                TimerCard(
                    timer,
                    now,
                    endsAt = state.endOf(timer),
                    app.timers,
                    app.scope,
                    pinned = source != null,
                    onPin = { if (source == null) pin(timer.asRecent) else unpin(source) },
                    onRename = { renamed = timer.id },
                    onDelete = { delete(timer) },
                    modifier = Modifier.animateItem(),
                )
            }
            section(R.string.pinned, pinnedOrder.timers, key = { it.id }) { timer ->
                val dragged = pinnedOrder.isDragged(timer)
                SwipeAway(
                    Icons.Outlined.PushPin,
                    MaterialTheme.colorScheme.secondaryContainer,
                    MaterialTheme.colorScheme.onSecondaryContainer,
                    onSwiped = { unpin(timer) },
                    modifier = if (dragged) Modifier.zIndex(1f).graphicsLayer { translationY = pinnedOrder.offset() } else Modifier.animateItem(),
                ) {
                    RecentTimerCard(
                        timer.asRecent,
                        pinned = timer,
                        order = pinnedOrder.takeIf { state.pinned.size > 1 },
                        onStart = { app.scope.launch { app.timers.startPinned(timer.id, orElse = timer.asRecent) } },
                        action = {
                            IconButton(onClick = { edited = timer.id }) {
                                Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.edit_timer))
                            }
                        },
                    )
                }
            }
            section(R.string.recent, state.recents, key = { "${it.duration} ${it.cue} ${it.sound} ${it.label}" }) { timer ->
                val delete = {
                    app.scope.launch { app.timers.forget(timer) }
                    Unit
                }
                SwipeToDelete(delete, Modifier.animateItem()) {
                    RecentTimerCard(
                        timer,
                        pinned = null,
                        order = null,
                        onStart = { app.scope.launch { app.timers.start(timer) } },
                        action = { PinButton(pinned = false, onClick = { pin(timer) }) },
                        modifier = Modifier.deleteAction(delete),
                    )
                }
            }
        }
    }

    state.timers.firstOrNull { it.id == renamed }?.let { timer ->
        NameDialog(
            title = stringResource(R.string.name),
            name = timer.label,
            onDismiss = { renamed = null },
            onConfirm = { name ->
                app.scope.launch { app.timers.rename(timer.id, name) }
                renamed = null
            },
        )
    }
}

private fun <T> LazyListScope.section(@StringRes title: Int, timers: List<T>, key: (T) -> String, card: @Composable LazyItemScope.(T) -> Unit) {
    if (timers.isEmpty()) return
    item(key = title) {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.animateItem().padding(start = 4.dp, top = 12.dp),
        )
    }
    items(timers, key) { card(it) }
}

@Composable
private fun SwipeToDelete(onDelete: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    // Each theme has only one of them in a strong red.
    val (red, onRed) = if (isSystemInDarkTheme()) colors.errorContainer to colors.onErrorContainer else colors.error to colors.onError
    SwipeAway(Icons.Outlined.Delete, red, onRed, onDelete, modifier, content)
}

/** [icon] shows behind [content], on [color] once letting go calls [onSwiped]. */
@Composable
private fun SwipeAway(
    icon: ImageVector,
    color: Color,
    onColor: Color,
    onSwiped: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    // Not saved: a timer deleted then started again would come back swiped away.
    val state = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, positionalThreshold = { it / 2 }) }
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            val colors = MaterialTheme.colorScheme
            // The target changes halfway, like the threshold above.
            val leaves = state.targetValue != SwipeToDismissBoxValue.Settled
            Box(
                Modifier.fillMaxSize().background(if (leaves) color else colors.surfaceContainerHighest, CardDefaults.shape).padding(horizontal = 20.dp),
                contentAlignment = if (state.dismissDirection == SwipeToDismissBoxValue.EndToStart) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Icon(icon, contentDescription = null, tint = if (leaves) onColor else colors.onSurfaceVariant)
            }
        },
        modifier = modifier,
        onDismiss = { onSwiped() },
        content = content,
    )
}

/** Deletes without swiping, for the accessibility services. */
@Composable
private fun Modifier.deleteAction(onDelete: () -> Unit): Modifier {
    val label = stringResource(R.string.delete_timer)
    return semantics { customActions = listOf(CustomAccessibilityAction(label) { onDelete(); true }) }
}

/** A timer to start again with one tap. */
@Composable
private fun RecentTimerCard(
    recent: RecentTimer,
    /** Null for one that is not. */
    pinned: PinnedTimer?,
    /** Null when there is nothing to reorder it with. */
    order: PinnedOrder?,
    onStart: () -> Unit,
    action: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val dragged = pinned != null && order?.isDragged(pinned) == true
    val container = when {
        // In the dark theme the shadow does not show.
        dragged -> colors.surfaceContainerHigh
        pinned != null -> colors.surfaceContainerLowest
        else -> colors.surfaceContainer
    }
    val content = if (pinned != null) colors.onSurfaceVariant else colors.onSurfaceVariant.copy(alpha = 0.7f)
    val duration = formatTimerDuration(LocalContext.current, recent.duration)
    Card(
        onClick = onStart,
        modifier = modifier.fillMaxWidth().then(if (pinned != null && order != null) Modifier.moveActions(pinned, order) else Modifier),
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
        elevation = CardDefaults.cardElevation(defaultElevation = if (dragged) 8.dp else 0.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).then(if (pinned != null && order != null) Modifier.dragToReorder(pinned, order, afterLongPress = true) else Modifier).heightIn(min = 64.dp).padding(start = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.start))
                Text(duration, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Light, maxLines = 1)
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (recent.label.isNotEmpty()) {
                        Text(recent.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    }
                    if (recent.cue != null) Icon(Icons.Outlined.Sensors, contentDescription = recent.cue.name, modifier = Modifier.size(16.dp))
                }
            }
            action()
            if (pinned != null && order != null) DragHandle(pinned, order) else Spacer(Modifier.width(4.dp))
        }
    }
}

@Composable
private fun DragHandle(timer: PinnedTimer, order: PinnedOrder) {
    // Without its own taps, touching the handle would start the timer.
    val taps = Modifier.pointerInput(Unit) { detectTapGestures { } }
    Box(Modifier.size(48.dp).dragToReorder(timer, order, afterLongPress = false).then(taps), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.DragIndicator, contentDescription = null)
    }
}

/** Reorders without dragging, for the accessibility services. */
@Composable
private fun Modifier.moveActions(timer: PinnedTimer, order: PinnedOrder): Modifier {
    val up = stringResource(R.string.move_up)
    val down = stringResource(R.string.move_down)
    val index = order.timers.indexOf(timer)
    // Compose crashes when the order changes if the semantics of a card that left the screen read it.
    val actions = listOfNotNull(
        CustomAccessibilityAction(up) { order.move(timer, -1); true }.takeIf { index > 0 },
        CustomAccessibilityAction(down) { order.move(timer, 1); true }.takeIf { index < order.timers.lastIndex },
    )
    return semantics { customActions = actions }
}

@Composable
private fun Modifier.dragToReorder(timer: PinnedTimer, order: PinnedOrder, afterLongPress: Boolean): Modifier {
    val haptics = LocalHapticFeedback.current
    return pointerInput(timer, order) {
        val start = { _: Offset ->
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            order.start(timer)
        }
        val drag = { change: PointerInputChange, amount: Offset ->
            change.consume()
            order.drag(amount.y)
        }
        if (afterLongPress) {
            detectDragGesturesAfterLongPress(start, order::drop, order::drop, drag)
        } else {
            detectDragGestures(start, order::drop, order::drop, drag)
        }
    }
}

@Composable
private fun PinButton(pinned: Boolean, onClick: () -> Unit) {
    IconButton(onClick) {
        if (pinned) {
            Icon(Icons.Filled.PushPin, contentDescription = stringResource(R.string.unpin), tint = MaterialTheme.colorScheme.primary)
        } else {
            Icon(Icons.Outlined.PushPin, contentDescription = stringResource(R.string.pin))
        }
    }
}

@Composable
private fun TimerCard(
    timer: Timer,
    now: Long,
    /** In wall time. Unused unless it runs. */
    endsAt: Long,
    timers: Timers,
    scope: CoroutineScope,
    pinned: Boolean,
    onPin: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
            PinButton(pinned, onPin)
            if (ended) {
                IconButton(onClick = { scope.launch { timers.restart(timer.id) } }) {
                    Icon(Icons.Filled.Replay, contentDescription = stringResource(R.string.restart))
                }
            } else {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.delete_timer))
                }
            }
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    formatRemaining(remaining),
                    fontSize = 56.sp,
                    fontWeight = FontWeight.Light,
                    color = if (timer.phase == TimerPhase.PAUSED) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.alignBy(LastBaseline),
                )
                if (timer.phase == TimerPhase.RUNNING) EndTime(endsAt, remaining, Modifier.weight(1f).alignBy(LastBaseline))
            }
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
                ) {
                    if (paused) IconText(Icons.Filled.RestartAlt, stringResource(R.string.reset)) else IconText(Icons.Outlined.MoreTime, stringResource(R.string.add_minute))
                }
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
                    when (timer.phase) {
                        TimerPhase.RUNNING -> IconText(Icons.Filled.Pause, stringResource(R.string.pause))
                        TimerPhase.PAUSED -> IconText(Icons.Filled.PlayArrow, stringResource(R.string.resume))
                        TimerPhase.RINGING, TimerPhase.FINISHED -> IconText(Icons.Filled.Stop, stringResource(R.string.stop))
                    }
                }
            }
        }
    }
}

@Composable
private fun EndTime(endsAt: Long, remaining: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Outlined.NotificationsActive,
            contentDescription = stringResource(R.string.rings_at),
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            // The time alone is enough to tell the day within a day.
            if (remaining < DateUtils.DAY_IN_MILLIS) formatTime(context, endsAt) else formatDateTime(context, endsAt),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.End,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TimerName(timer: Timer, onRename: () -> Unit) {
    EditableName(labelAndDuration(LocalContext.current, timer.asRecent), onRename)
}
