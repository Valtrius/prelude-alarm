package com.preludealarm.android.ui.timers

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.preludealarm.android.R
import com.preludealarm.android.delivery.SendFailure
import com.preludealarm.android.model.Cue
import com.preludealarm.android.settings.KeypadKind
import com.preludealarm.android.settings.Settings
import com.preludealarm.android.timer.RecentTimer
import com.preludealarm.android.timer.TimerCue
import com.preludealarm.android.timer.TimerSound
import com.preludealarm.android.ui.IconText
import com.preludealarm.android.ui.Keypad
import com.preludealarm.android.ui.NameDialog
import com.preludealarm.android.ui.SettingsAction
import com.preludealarm.android.ui.SystemKeypadField

/** Types a duration to start. */
@Composable
fun TimerSetupScreen(
    keypad: KeypadKind,
    onStart: (duration: Long) -> Unit,
    onClose: (() -> Unit)?,
    onSettings: () -> Unit,
) {
    val entry = rememberSaveable(stateSaver = DurationEntry.SAVER) { mutableStateOf(DurationEntry()) }
    DurationScreen(
        title = stringResource(if (onClose == null) R.string.timer else R.string.new_timer),
        entry = entry,
        keypad = keypad,
        onClose = onClose,
        actions = { if (onClose == null) SettingsAction(onSettings) },
        confirmIcon = Icons.Filled.PlayArrow,
        confirmText = stringResource(R.string.start),
        onConfirm = {
            onStart(entry.value.millis)
            entry.value = DurationEntry()
        },
    )
}

/** Changes a [pinned] timer. */
@Composable
fun PinnedTimerScreen(
    pinned: RecentTimer,
    settings: Settings,
    knownCueNames: List<String>,
    onSave: (RecentTimer) -> Unit,
    onUnpin: () -> Unit,
    onSendTest: (RecentTimer, (SendFailure?) -> Unit) -> Unit,
    onClose: () -> Unit,
) {
    val entry = rememberSaveable(stateSaver = DurationEntry.SAVER) { mutableStateOf(DurationEntry.showing(pinned.duration)) }
    var label by rememberSaveable { mutableStateOf(pinned.label) }
    var naming by rememberSaveable { mutableStateOf(false) }
    // Empty without a cue.
    var cueName by rememberSaveable { mutableStateOf(pinned.cue?.name.orEmpty()) }
    var retryWindow by rememberSaveable { mutableIntStateOf(pinned.cue?.retryWindowMinutes ?: Cue.DEFAULT_RETRY_WINDOW_MINUTES) }
    val cue = if (cueName.isEmpty()) null else TimerCue(cueName, retryWindow)
    var editingCue by rememberSaveable { mutableStateOf(false) }
    // Null with the default sound.
    var soundUri by rememberSaveable { mutableStateOf(pinned.sound?.uri) }
    var soundTitle by rememberSaveable { mutableStateOf(pinned.sound?.title) }
    val sound = soundUri?.let { TimerSound(it, soundTitle) }
    DurationScreen(
        title = stringResource(R.string.edit_timer),
        entry = entry,
        keypad = settings.keypad,
        onClose = onClose,
        actions = {
            IconButton(onClick = onUnpin) {
                Icon(Icons.Filled.PushPin, contentDescription = stringResource(R.string.unpin), tint = MaterialTheme.colorScheme.primary)
            }
        },
        confirmIcon = Icons.Filled.Check,
        confirmText = stringResource(R.string.save),
        onConfirm = { onSave(RecentTimer(entry.value.millis, label, cue, sound)) },
        name = {
            val hint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            val style = MaterialTheme.typography.titleLarge
            EditableName(label.ifBlank { stringResource(R.string.name) }, onEdit = { naming = true }, if (label.isBlank()) style.copy(color = hint) else style)
        },
        options = {
            // A name can be long: it leaves the other button the room it needs, or half of it when both have one.
            val rest = Modifier.weight(1f, fill = false)
            TimerSoundButton(sound, onChoose = { uri, title -> soundUri = uri; soundTitle = title }, if (sound != null) rest else Modifier)
            // Of no use to those without Home Assistant.
            if (cue != null || settings.isConnectionConfigured) TimerCueButton(cue, onClick = { editingCue = true }, if (cue != null || sound == null) rest else Modifier)
        },
    )
    if (editingCue) {
        TimerCueSheet(
            cue = cue,
            knownNames = knownCueNames,
            device = settings.device,
            onDismiss = { editingCue = false },
            onSave = {
                cueName = it.name
                retryWindow = it.retryWindowMinutes
                editingCue = false
            },
            onDelete = {
                cueName = ""
                editingCue = false
            },
            onSendTest = { tested, onResult -> onSendTest(RecentTimer(entry.value.millis, label, tested), onResult) },
        )
    }
    if (naming) {
        NameDialog(
            title = stringResource(R.string.name),
            name = label,
            onDismiss = { naming = false },
            onConfirm = {
                label = it
                naming = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DurationScreen(
    title: String,
    entry: MutableState<DurationEntry>,
    keypad: KeypadKind,
    onClose: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit,
    confirmIcon: ImageVector,
    confirmText: String,
    onConfirm: () -> Unit,
    name: @Composable () -> Unit = {},
    options: @Composable RowScope.() -> Unit = {},
) {
    var entry by entry
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    if (onClose != null) IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close)) }
                },
                actions = actions,
            )
        },
    ) { padding ->
        val content = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
        val canConfirm = entry.millis > 0
        val duration = @Composable { modifier: Modifier, alone: Boolean ->
            Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
                if (!alone) name()
                if (keypad == KeypadKind.SYSTEM) {
                    SystemKeypadField(entry.digits, onEdit = { entry = entry.edit(it); entry.digits }, onDone = { if (canConfirm) onConfirm() }, Modifier.weight(1f)) { DurationDisplay(entry) }
                } else {
                    DurationDisplay(entry, Modifier.weight(1f))
                }
                if (!alone) Row(content = options)
            }
        }
        val confirm = @Composable {
            Button(onClick = onConfirm, enabled = canConfirm, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                IconText(confirmIcon, confirmText, MaterialTheme.typography.titleLarge, 24.dp)
            }
        }
        val keys = @Composable { modifier: Modifier ->
            Keypad(onType = { entry = entry.type(it) }, onBackspace = { entry = entry.backspace() }, modifier)
        }
        when {
            // The system keyboard leaves room for little more than a line.
            landscape && keypad == KeypadKind.SYSTEM -> Row(content, horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
                BoxWithConstraints(Modifier.weight(1f)) { duration(Modifier, maxHeight < 140.dp) }
                Box(Modifier.weight(1f)) { confirm() }
            }
            landscape -> Row(content, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    duration(Modifier.weight(1f), false)
                    confirm()
                }
                keys(Modifier.weight(1f).fillMaxHeight())
            }
            else -> Column(content, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                duration(Modifier.weight(1f), false)
                if (keypad == KeypadKind.APP) {
                    Box(Modifier.weight(3f), contentAlignment = Alignment.BottomCenter) { keys(Modifier.heightIn(max = 380.dp)) }
                }
                confirm()
            }
        }
    }
}

/** Shows hours, minutes and seconds, with the positions not typed yet dimmed. */
@Composable
private fun DurationDisplay(entry: DurationEntry, modifier: Modifier = Modifier) {
    val typed = MaterialTheme.colorScheme.onSurface
    val pending = MaterialTheme.colorScheme.outlineVariant
    val firstTyped = 6 - entry.digits.length
    val groups = listOf(
        entry.hours to stringResource(R.string.hours_symbol),
        entry.minutes to stringResource(R.string.minutes_symbol),
        entry.seconds to stringResource(R.string.seconds_symbol),
    )
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            buildAnnotatedString {
                groups.forEachIndexed { group, (digits, unit) ->
                    if (group > 0) append(' ')
                    digits.forEachIndexed { index, digit ->
                        withStyle(SpanStyle(color = if (group * 2 + index >= firstTyped) typed else pending)) { append(digit) }
                    }
                    withStyle(SpanStyle(color = if (group * 2 + 1 >= firstTyped) typed else pending, fontSize = 0.45.em)) { append(unit) }
                }
            },
            fontWeight = FontWeight.Light,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
            autoSize = TextAutoSize.StepBased(maxFontSize = 64.sp),
        )
    }
}

/** Opens the dialog that changes a name. */
@Composable
fun EditableName(text: String, onEdit: () -> Unit, style: TextStyle = MaterialTheme.typography.bodyMedium) {
    Row(
        Modifier.clickable(onClickLabel = stringResource(R.string.rename), onClick = onEdit).heightIn(min = 48.dp).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
