package com.preludealarm.android.ui.timers

import android.content.res.Configuration
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.preludealarm.android.R
import com.preludealarm.android.settings.KeypadKind
import com.preludealarm.android.timer.RecentTimer
import com.preludealarm.android.ui.IconText
import com.preludealarm.android.ui.Keypad
import com.preludealarm.android.ui.SettingsAction
import com.preludealarm.android.ui.SystemKeypadField
import com.preludealarm.android.ui.formatSeconds
import kotlinx.coroutines.launch

/** Types a duration to start, or starts a recent timer again. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimerSetupScreen(
    pinned: List<RecentTimer>,
    recents: List<RecentTimer>,
    keypad: KeypadKind,
    onStart: (duration: Long, label: String) -> Unit,
    onPin: (RecentTimer) -> Unit,
    onUnpin: (RecentTimer) -> Unit,
    onClose: (() -> Unit)?,
    onSettings: () -> Unit,
) {
    var entry by rememberSaveable(stateSaver = EntrySaver) { mutableStateOf(DurationEntry()) }
    val start = {
        onStart(entry.millis, "")
        entry = DurationEntry()
    }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (onClose == null) R.string.timer else R.string.new_timer)) },
                navigationIcon = {
                    if (onClose != null) IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close)) }
                },
                actions = { if (onClose == null) SettingsAction(onSettings) },
            )
        },
    ) { padding ->
        val content = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
        val canStart = entry.millis > 0
        val duration = @Composable { modifier: Modifier ->
            if (keypad == KeypadKind.SYSTEM) {
                SystemKeypadField(entry.digits, onEdit = { entry = entry.edit(it) }, onDone = { if (canStart) start() }, modifier) { DurationDisplay(entry) }
            } else {
                DurationDisplay(entry, modifier)
            }
        }
        val recentTimers = @Composable { Recents(pinned, recents, onStart, onPin, onUnpin) }
        val keys = @Composable { modifier: Modifier ->
            Keypad(onType = { entry = entry.type(it) }, onBackspace = { entry = entry.backspace() }, modifier)
        }
        when {
            // The system keyboard leaves room for little more than a line.
            landscape && keypad == KeypadKind.SYSTEM -> BoxWithConstraints(content, contentAlignment = Alignment.Center) {
                val showRecents = maxHeight >= 128.dp
                Row(horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
                    duration(Modifier.weight(1f))
                    Column(Modifier.weight(1f)) {
                        if (showRecents) recentTimers()
                        StartButton(canStart, start)
                    }
                }
            }
            landscape -> Row(content, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    duration(Modifier.weight(1f))
                    recentTimers()
                    StartButton(canStart, start)
                }
                keys(Modifier.weight(1f).fillMaxHeight())
            }
            else -> Column(content, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                duration(Modifier.weight(1f))
                recentTimers()
                if (keypad == KeypadKind.APP) {
                    Box(Modifier.weight(3f), contentAlignment = Alignment.BottomCenter) { keys(Modifier.heightIn(max = 380.dp)) }
                }
                StartButton(canStart, start)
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

@Composable
private fun Recents(
    pinned: List<RecentTimer>,
    recents: List<RecentTimer>,
    onStart: (Long, String) -> Unit,
    onPin: (RecentTimer) -> Unit,
    onUnpin: (RecentTimer) -> Unit,
) {
    if (pinned.isEmpty() && recents.isEmpty()) return
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (pinned + recents).forEach { recent ->
            key(recent) {
                val isPinned = recent in pinned
                RecentChip(
                    recent,
                    isPinned,
                    onClick = { onStart(recent.duration, recent.label) },
                    onLongClick = {
                        if (isPinned) {
                            onUnpin(recent)
                        } else {
                            onPin(recent)
                            // The chip moves to the front.
                            scope.launch { scroll.animateScrollTo(0) }
                        }
                    },
                )
            }
        }
    }
}

/** A chip with a long press, which the Material ones lack. */
@Composable
private fun RecentChip(recent: RecentTimer, pinned: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val duration = formatSeconds(LocalContext.current, (recent.duration / 1000).toInt())
    Surface(
        modifier = Modifier.minimumInteractiveComponentSize(),
        shape = SuggestionChipDefaults.shape,
        color = Color.Transparent,
        border = SuggestionChipDefaults.suggestionChipBorder(enabled = true),
    ) {
        Row(
            Modifier
                .combinedClickable(
                    onLongClickLabel = stringResource(if (pinned) R.string.unpin else R.string.pin),
                    onLongClick = onLongClick,
                    onClick = onClick,
                )
                .height(SuggestionChipDefaults.Height)
                .padding(start = if (pinned) 8.dp else 16.dp, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (pinned) {
                Icon(
                    Icons.Filled.PushPin,
                    contentDescription = stringResource(R.string.pinned),
                    modifier = Modifier.size(SuggestionChipDefaults.IconSize),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Text(if (recent.label.isBlank()) duration else "${recent.label} · $duration", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun StartButton(enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().height(64.dp)) {
        IconText(Icons.Filled.PlayArrow, stringResource(R.string.start), MaterialTheme.typography.titleLarge, 24.dp)
    }
}

private val EntrySaver = Saver<DurationEntry, String>(save = { it.digits }, restore = { DurationEntry(it) })
