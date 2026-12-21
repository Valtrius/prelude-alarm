package com.preludealarm.android.ringing

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.preludealarm.android.R
import com.preludealarm.android.app
import com.preludealarm.android.ui.formatRemaining
import com.preludealarm.android.ui.formatTime
import com.preludealarm.android.ui.theme.Coral
import com.preludealarm.android.ui.theme.Cream
import com.preludealarm.android.ui.theme.PreludeTheme
import com.preludealarm.android.ui.rememberTimeSinceBoot
import kotlinx.coroutines.launch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.AlarmOff
import androidx.compose.material.icons.outlined.MoreTime
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.graphics.vector.ImageVector
import com.preludealarm.android.ui.IconText

class RingingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        enableEdgeToEdge()
        val scheduler = app.scheduler
        val timers = app.timers
        setContent {
            PreludeTheme {
                val state by scheduler.state.collectAsStateWithLifecycle()
                val timerState by timers.state.collectAsStateWithLifecycle()
                val ring = state.ringing
                val timer = timerState.ringing
                val ended = ring == null && timer == null
                LaunchedEffect(ended) { if (ended) finish() }
                BackHandler { }
                if (ring != null) {
                    val alarm = state.alarm(ring.alarmId)
                    RingingContent(
                        time = alarm?.let { formatTime(LocalContext.current, it.hour, it.minute) }.orEmpty(),
                        label = alarm?.label.orEmpty(),
                        continuations = listOf(RingingAction(Icons.Outlined.Snooze, stringResource(R.string.snooze)) { lifecycleScope.launch { scheduler.snooze(ring.alarmId) } }),
                        stop = RingingAction(Icons.Outlined.AlarmOff, stringResource(R.string.dismiss)) { lifecycleScope.launch { scheduler.dismiss(ring.alarmId) } },
                    )
                } else if (timer != null) {
                    RingingContent(
                        time = formatRemaining(timer.remaining(rememberTimeSinceBoot(ticking = true))),
                        label = timer.label.ifBlank { stringResource(R.string.timer) },
                        continuations = listOf(
                            RingingAction(Icons.Outlined.MoreTime, stringResource(R.string.add_minute)) { lifecycleScope.launch { timers.addMinute(timer.id) } },
                            RingingAction(Icons.Filled.Replay, stringResource(R.string.restart)) { lifecycleScope.launch { timers.restart(timer.id) } },
                        ),
                        stop = RingingAction(Icons.Filled.Stop, stringResource(R.string.stop)) { lifecycleScope.launch { timers.remove(timer.id) } },
                    )
                }
            }
        }
    }
}

private val Maroon = Color(0xFF6B1510)

internal class RingingAction(val icon: ImageVector, val label: String, val run: () -> Unit)

@Composable
internal fun RingingContent(time: String, label: String, continuations: List<RingingAction>, stop: RingingAction) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val modifier = Modifier.fillMaxSize().background(Coral).safeDrawingPadding().padding(32.dp)
    if (landscape) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { RingingText(time, label) }
            RingingButtons(continuations, stop, Modifier.weight(1f))
        }
    } else {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            RingingText(time, label)
            Spacer(Modifier.weight(1f))
            RingingButtons(continuations, stop)
        }
    }
}

@Composable
private fun RingingText(time: String, label: String) {
    Text(
        time,
        fontWeight = FontWeight.Light,
        color = Cream,
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(maxFontSize = 88.sp),
    )
    if (label.isNotBlank()) Text(label, fontSize = 24.sp, color = Cream, textAlign = TextAlign.Center)
}

@Composable
private fun RingingButtons(continuations: List<RingingAction>, stop: RingingAction, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        // Three of them are too tall for a phone in landscape, so they share the height.
        val button = Modifier.weight(1f, fill = false)
        continuations.forEach { RingingButton(it, Maroon, Cream, button) }
        RingingButton(stop, Cream, Maroon, button)
    }
}

/** Large enough to hit half awake. */
@Composable
private fun RingingButton(action: RingingAction, container: Color, content: Color, modifier: Modifier) {
    Button(
        onClick = action.run,
        modifier = modifier.fillMaxWidth().height(104.dp),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
    ) { IconText(action.icon, action.label, LocalTextStyle.current.copy(fontSize = 28.sp, fontWeight = FontWeight.Medium), 36.dp) }
}
