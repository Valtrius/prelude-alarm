package com.preludealarm.android.ringing

import android.content.res.Configuration
import android.os.Bundle
import android.view.WindowManager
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
import com.preludealarm.android.ui.rememberCurrentTime
import com.preludealarm.android.ui.rememberTimeSinceBoot
import com.preludealarm.android.ui.timerName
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
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        setContent {
            PreludeTheme {
                val current by app.ringing.collectAsStateWithLifecycle(app.ringingNow)
                val ringing = current
                LaunchedEffect(ringing == null) { if (ringing == null) finish() }
                BackHandler { }
                val now = rememberCurrentTime()
                if (ringing != null) {
                    RingingContent(
                        time = when (ringing) {
                            is Ringing.OfAlarm -> formatTime(LocalContext.current, now)
                            is Ringing.OfTimer -> formatRemaining(ringing.timer.remaining(rememberTimeSinceBoot(ticking = true)))
                        },
                        label = when (ringing) {
                            is Ringing.OfAlarm -> alarmLabel(ringing, now)
                            is Ringing.OfTimer -> timerName(LocalContext.current, ringing.timer)
                        },
                        ringing = ringing,
                        onAction = { action -> lifecycleScope.launch { perform(action, ringing.id.of) } },
                    )
                }
            }
        }
    }

    private suspend fun perform(action: RingingAction, id: Long) = when (action) {
        RingingAction.SNOOZE -> app.scheduler.snooze(id)
        RingingAction.DISMISS -> app.scheduler.dismiss(id)
        RingingAction.ADD_MINUTE -> app.timers.addMinute(id)
        RingingAction.RESTART -> app.timers.restart(id)
        RingingAction.STOP -> app.timers.remove(id)
    }
}

/** Also tells the alarm time once it is no longer the current time, such as after a snooze. */
@Composable
private fun alarmLabel(ringing: Ringing.OfAlarm, now: Long): String {
    val context = LocalContext.current
    val alarmTime = formatTime(context, ringing.ring.alarmTime)
    if (alarmTime == formatTime(context, now)) return ringing.label
    return ringing.label.ifBlank { stringResource(R.string.alarm) } + " · " + alarmTime
}

private val Maroon = Color(0xFF6B1510)

private val RingingAction.icon: ImageVector
    get() = when (this) {
        RingingAction.SNOOZE -> Icons.Outlined.Snooze
        RingingAction.DISMISS -> Icons.Outlined.AlarmOff
        RingingAction.ADD_MINUTE -> Icons.Outlined.MoreTime
        RingingAction.RESTART -> Icons.Filled.Replay
        RingingAction.STOP -> Icons.Filled.Stop
    }

@Composable
internal fun RingingContent(time: String, label: String, ringing: Ringing, onAction: (RingingAction) -> Unit) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val modifier = Modifier.fillMaxSize().background(Coral).safeDrawingPadding().padding(32.dp)
    if (landscape) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { RingingText(time, label) }
            RingingButtons(ringing, onAction, Modifier.weight(1f))
        }
    } else {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            RingingText(time, label)
            Spacer(Modifier.weight(1f))
            RingingButtons(ringing, onAction)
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
private fun RingingButtons(ringing: Ringing, onAction: (RingingAction) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        // Three of them are too tall for a phone in landscape, so they share the height.
        val button = Modifier.weight(1f, fill = false)
        ringing.actions.forEach { action ->
            val ends = action == ringing.actions.last()
            RingingButton(action.icon, ringing.name(action, LocalContext.current), { onAction(action) }, if (ends) Cream else Maroon, if (ends) Maroon else Cream, button)
        }
    }
}

/** Large enough to hit half awake. */
@Composable
private fun RingingButton(icon: ImageVector, text: String, onClick: () -> Unit, container: Color, content: Color, modifier: Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(104.dp),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
    ) { IconText(icon, text, LocalTextStyle.current.copy(fontSize = 28.sp, fontWeight = FontWeight.Medium), 36.dp) }
}
