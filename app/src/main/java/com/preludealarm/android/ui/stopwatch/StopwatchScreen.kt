package com.preludealarm.android.ui.stopwatch

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.preludealarm.android.R
import com.preludealarm.android.app
import com.preludealarm.android.stopwatch.Stopwatch
import com.preludealarm.android.stopwatch.StopwatchState
import com.preludealarm.android.ui.IconText
import com.preludealarm.android.ui.SettingsAction
import com.preludealarm.android.ui.formatElapsed
import com.preludealarm.android.ui.rememberTimeSinceBoot
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StopwatchScreen(onSettings: () -> Unit) {
    val stopwatch = LocalContext.current.app.stopwatch
    val state by stopwatch.state.collectAsStateWithLifecycle()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.stopwatch)) }, actions = { SettingsAction(onSettings) })
        },
    ) { padding ->
        val elapsed = state.elapsed(rememberTimeSinceBoot(state.running, REFRESH_MILLIS))
        val content = Modifier.fillMaxSize().padding(padding).padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
        if (landscape) {
            Row(content, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    ElapsedTime(elapsed, Modifier.weight(1f))
                    Actions(state, stopwatch)
                }
                if (state.laps.isNotEmpty()) Laps(state, elapsed, Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Column(content, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ElapsedTime(elapsed, Modifier.weight(1f))
                if (state.laps.isNotEmpty()) Laps(state, elapsed, Modifier.weight(2f))
                Actions(state, stopwatch)
            }
        }
    }
}

@Composable
private fun ElapsedTime(elapsed: Long, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            buildAnnotatedString {
                val text = formatElapsed(elapsed)
                append(text.dropLast(HUNDREDTHS_LENGTH))
                withStyle(SpanStyle(fontSize = 0.6.em)) { append(text.takeLast(HUNDREDTHS_LENGTH)) }
            },
            fontWeight = FontWeight.Light,
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(maxFontSize = 80.sp),
        )
    }
}

/** The laps, latest first, under the one in progress. */
@Composable
private fun Laps(state: StopwatchState, elapsed: Long, modifier: Modifier = Modifier) {
    val durations = state.lapDurations
    val fastest = durations.min()
    val slowest = durations.max()
    val list = rememberLazyListState()
    LaunchedEffect(durations.size) { list.animateScrollToItem(0) }

    LazyColumn(modifier.fillMaxWidth(), state = list) {
        item(key = durations.size) { Lap(durations.size + 1, elapsed - state.laps.last(), elapsed) }
        items(durations.indices.reversed().toList(), key = { it }) { index ->
            HorizontalDivider()
            Lap(
                number = index + 1,
                duration = durations[index],
                end = state.laps[index],
                pace = when {
                    durations.size < 2 -> null
                    durations[index] == fastest -> Pace.FASTEST
                    durations[index] == slowest -> Pace.SLOWEST
                    else -> null
                },
            )
        }
    }
}

private enum class Pace(@StringRes val title: Int, @DrawableRes val icon: Int) {
    FASTEST(R.string.fastest_lap, R.drawable.ic_rabbit),
    SLOWEST(R.string.slowest_lap, R.drawable.ic_turtle),
}

@Composable
private fun Lap(number: Int, duration: Long, end: Long, pace: Pace? = null) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.lap_number, number), color = secondary)
            if (pace != null) {
                Icon(
                    painterResource(pace.icon),
                    contentDescription = stringResource(pace.title),
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Text(formatElapsed(duration), textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 80.dp))
        Text(formatElapsed(end), color = secondary, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 80.dp))
    }
}

@Composable
private fun Actions(state: StopwatchState, stopwatch: Stopwatch) {
    val scope = LocalContext.current.app.scope
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            state.running -> {
                SecondaryAction(Icons.Outlined.Flag, stringResource(R.string.lap)) { scope.launch { stopwatch.lap() } }
                PrimaryAction(Icons.Filled.Pause, stringResource(R.string.pause)) { scope.launch { stopwatch.pause() } }
            }
            state.pausedElapsed > 0 -> {
                SecondaryAction(Icons.Filled.RestartAlt, stringResource(R.string.reset)) { scope.launch { stopwatch.reset() } }
                PrimaryAction(Icons.Filled.PlayArrow, stringResource(R.string.resume)) { scope.launch { stopwatch.start() } }
            }
            else -> PrimaryAction(Icons.Filled.PlayArrow, stringResource(R.string.start)) { scope.launch { stopwatch.start() } }
        }
    }
}

@Composable
private fun RowScope.PrimaryAction(icon: ImageVector, text: String, onClick: () -> Unit) {
    Button(onClick, Modifier.weight(1f).height(64.dp), contentPadding = ActionPadding) { IconText(icon, text, MaterialTheme.typography.titleLarge, 24.dp) }
}

@Composable
private fun RowScope.SecondaryAction(icon: ImageVector, text: String, onClick: () -> Unit) {
    FilledTonalButton(onClick, Modifier.weight(1f).height(64.dp), contentPadding = ActionPadding) { IconText(icon, text, MaterialTheme.typography.titleLarge, 24.dp) }
}

private val ActionPadding = PaddingValues(horizontal = 12.dp)

private const val REFRESH_MILLIS = 30L

/** The separator and two digits. */
private const val HUNDREDTHS_LENGTH = 3
