package com.preludealarm.android.ui.timers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.preludealarm.android.R
import com.preludealarm.android.delivery.SendFailure
import com.preludealarm.android.model.Cue
import com.preludealarm.android.timer.TimerCue
import com.preludealarm.android.ui.IconText
import com.preludealarm.android.ui.editor.CueActions
import com.preludealarm.android.ui.editor.CueNameField
import com.preludealarm.android.ui.editor.CueSheetFrame

@Composable
fun TimerCueButton(cue: TimerCue?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick, modifier) { IconText(Icons.Outlined.Sensors, cue?.name ?: stringResource(R.string.add_cue), shrinks = cue == null) }
}

@Composable
fun TimerCueSheet(
    cue: TimerCue?,
    knownNames: List<String>,
    device: String,
    onDismiss: () -> Unit,
    onSave: (TimerCue) -> Unit,
    onDelete: () -> Unit,
    onSendTest: (TimerCue, (SendFailure?) -> Unit) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(cue?.name.orEmpty()) }
    var retry by rememberSaveable { mutableIntStateOf(cue?.retryWindowMinutes ?: Cue.DEFAULT_RETRY_WINDOW_MINUTES) }
    val candidate = TimerCue(name, retry)
    CueSheetFrame(
        canSave = candidate.isValid,
        onDismiss = onDismiss,
        onSave = { onSave(candidate) },
        onDelete = onDelete.takeIf { cue != null },
    ) {
        Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                stringResource(R.string.cue_at_timer_end),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            CueNameField(
                name = name,
                onChange = { name = it },
                suggestions = knownNames.filter { it != cue?.name && it.contains(name) },
                error = if (name.isEmpty() || candidate.isValid) null else stringResource(R.string.name_rule),
                device = device,
            )
        }
        CueActions(
            name = name,
            device = device,
            retryWindowMinutes = retry,
            enabled = candidate.isValid,
            onRetry = { retry = it },
            onSendTest = { onSendTest(candidate, it) },
        )
    }
}
