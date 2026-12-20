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
import com.preludealarm.android.ui.formatTime
import com.preludealarm.android.ui.theme.Coral
import com.preludealarm.android.ui.theme.Cream
import com.preludealarm.android.ui.theme.PreludeTheme
import kotlinx.coroutines.launch

class RingingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        enableEdgeToEdge()
        val scheduler = app.scheduler
        setContent {
            PreludeTheme {
                val state by scheduler.state.collectAsStateWithLifecycle()
                val ring = state.ringing
                LaunchedEffect(ring == null) { if (ring == null) finish() }
                BackHandler { }
                if (ring != null) {
                    val alarm = state.alarm(ring.alarmId)
                    RingingContent(
                        time = alarm?.let { formatTime(LocalContext.current, it.hour, it.minute) }.orEmpty(),
                        label = alarm?.label.orEmpty(),
                        onSnooze = { lifecycleScope.launch { scheduler.snooze(ring.alarmId) } },
                        onDismiss = { lifecycleScope.launch { scheduler.dismiss(ring.alarmId) } },
                    )
                }
            }
        }
    }
}

private val Maroon = Color(0xFF6B1510)

@Composable
internal fun RingingContent(time: String, label: String, onSnooze: () -> Unit, onDismiss: () -> Unit) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val modifier = Modifier.fillMaxSize().background(Coral).safeDrawingPadding().padding(32.dp)
    if (landscape) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { AlarmText(time, label) }
            Column(Modifier.weight(1f)) { RingingButtons(onSnooze, onDismiss) }
        }
    } else {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            AlarmText(time, label)
            Spacer(Modifier.weight(1f))
            RingingButtons(onSnooze, onDismiss)
        }
    }
}

@Composable
private fun AlarmText(time: String, label: String) {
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
private fun RingingButtons(onSnooze: () -> Unit, onDismiss: () -> Unit) {
    RingingButton(stringResource(R.string.snooze), Maroon, Cream, onSnooze)
    Spacer(Modifier.height(20.dp))
    RingingButton(stringResource(R.string.dismiss), Cream, Maroon, onDismiss)
}

/** Large enough to hit half awake. */
@Composable
private fun RingingButton(label: String, container: Color, content: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(104.dp),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
    ) { Text(label, fontSize = 28.sp, fontWeight = FontWeight.Medium) }
}
