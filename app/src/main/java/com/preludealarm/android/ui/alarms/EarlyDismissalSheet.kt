package com.preludealarm.android.ui.alarms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.preludealarm.android.R
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Occurrence
import com.preludealarm.android.ui.Link
import com.preludealarm.android.ui.StepMark
import com.preludealarm.android.ui.TimelineRow
import com.preludealarm.android.ui.formatDay
import com.preludealarm.android.ui.formatTime
import com.preludealarm.android.ui.timelineGutter
import com.preludealarm.android.ui.timelineTimeStyle
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Shows what is left of an occurrence if it is dismissed at [now], before it rings, and the date of the [next] one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EarlyDismissalSheet(alarm: Alarm, occurrence: Occurrence, next: LocalDate?, now: Long, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val context = LocalContext.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    fun close(then: () -> Unit) {
        if (closing) return
        closing = true
        scope.launch { sheet.hide() }.invokeOnCompletion { then() }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp)) {
            Text(stringResource(R.string.dismiss_early_title, formatTime(context, occurrence.alarmTime)), style = MaterialTheme.typography.titleLarge)
            if (next != null) {
                Text(
                    stringResource(R.string.next_occurrence, formatDay(context, next)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val steps = earlyDismissalSteps(alarm, occurrence, now)
        val gutter = timelineGutter(steps.map { formatTime(context, it.at) })
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
            steps.forEachIndexed { index, step ->
                StepRow(
                    step = step,
                    past = step.at < now,
                    gutter = gutter,
                    above = if (index == 0) null else Link.SOLID,
                    below = if (index == steps.lastIndex) null else Link.SOLID,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            TextButton(onClick = { close(onDismiss) }) { Text(stringResource(R.string.cancel)) }
            Button(onClick = { close(onConfirm) }) { Text(stringResource(R.string.dismiss)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StepRow(step: DismissedStep, past: Boolean, gutter: Dp, above: Link?, below: Link?) {
    val colors = MaterialTheme.colorScheme
    val color = when {
        step is DismissedStep.Dismissal -> colors.primary
        past || step is DismissedStep.Ringing -> colors.onSurfaceVariant
        else -> colors.onSurface
    }
    val decoration = if (step is DismissedStep.Ringing) TextDecoration.LineThrough else null
    val weight = if (past || step is DismissedStep.Ringing) FontWeight.Normal else FontWeight.Medium
    val mark = when (step) {
        is DismissedStep.Dismissal -> StepMark(colors.primary, radius = 9.dp)
        is DismissedStep.Ringing -> StepMark(colors.outline, fill = BottomSheetDefaults.ContainerColor, radius = 9.dp)
        is DismissedStep.CueSent -> StepMark(colors.primary, fill = if (past) colors.primary else BottomSheetDefaults.ContainerColor)
    }
    TimelineRow(
        time = formatTime(LocalContext.current, step.at),
        gutter = gutter,
        above = above,
        below = below,
        mark = mark,
        timeStyle = timelineTimeStyle.copy(color = color, textDecoration = decoration),
    ) {
        val text = when (step) {
            is DismissedStep.Dismissal -> stringResource(R.string.dismissal)
            is DismissedStep.Ringing -> stringResource(R.string.alarm_rings)
            is DismissedStep.CueSent -> step.name
        }
        Text(text, style = MaterialTheme.typography.bodyLarge, fontWeight = weight, color = color, textDecoration = decoration)
    }
}
