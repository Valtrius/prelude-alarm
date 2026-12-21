package com.preludealarm.android.ui.editor

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.preludealarm.android.R
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.cueProblems
import com.preludealarm.android.model.cueTime
import com.preludealarm.android.model.cuesInOrder
import com.preludealarm.android.ui.formatDuration
import com.preludealarm.android.ui.formatOffset
import com.preludealarm.android.ui.formatSeconds
import com.preludealarm.android.ui.formatTime
import java.time.LocalTime

private val Edge = 16.dp
private val SpineWidth = 40.dp
private val CardMargin = 4.dp

/** How the spine reaches a step: its time is known, or depends on when the alarm is dismissed. */
private enum class Link { SOLID, DASHED }

/** The cues of an alarm around the moment it rings, in the order they are sent, with what happens then. */
@Composable
fun CueTimeline(alarm: Alarm, onCue: (Cue) -> Unit, onAdd: () -> Unit, update: ((Alarm) -> Alarm) -> Unit) {
    val context = LocalContext.current
    val timeStyle = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum", textAlign = TextAlign.End)
    val (atDismissal, timed) = alarm.cuesInOrder().partition { it.anchor == Anchor.DISMISSAL }
    val (before, after) = timed.partition { it.offsetMinutes < 0 }

    fun format(time: LocalTime) = formatTime(context, time.hour, time.minute)
    val measurer = rememberTextMeasurer()
    val gutter = with(LocalDensity.current) {
        (timed.map(alarm::cueTime) + alarm.time).maxOf { measurer.measure(format(it), timeStyle.copy(fontWeight = FontWeight.Medium)).size.width }.toDp()
    }

    Column(Modifier.fillMaxWidth()) {
        before.forEachIndexed { index, cue ->
            CueRow(alarm, cue, format(alarm.cueTime(cue)), timeStyle, gutter, if (index == 0) null else Link.SOLID, Link.SOLID) { onCue(cue) }
        }
        RingingStep(
            alarm = alarm,
            time = format(alarm.time),
            timeStyle = timeStyle,
            gutter = gutter,
            above = if (before.isEmpty()) null else Link.SOLID,
            below = if (after.isNotEmpty()) Link.SOLID else if (atDismissal.isNotEmpty()) Link.DASHED else null,
            update = update,
        )
        after.forEachIndexed { index, cue ->
            val below = if (index < after.lastIndex) Link.SOLID else if (atDismissal.isNotEmpty()) Link.DASHED else null
            CueRow(alarm, cue, format(alarm.cueTime(cue)), timeStyle, gutter, Link.SOLID, below) { onCue(cue) }
        }
        if (atDismissal.isNotEmpty()) {
            Text(
                stringResource(R.string.cue_at_dismissal),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().spine(gutter, Link.DASHED, Link.DASHED).padding(start = Edge + gutter + SpineWidth, top = 12.dp),
            )
        }
        atDismissal.forEachIndexed { index, cue ->
            CueRow(alarm, cue, null, timeStyle, gutter, Link.DASHED, if (index < atDismissal.lastIndex) Link.DASHED else null) { onCue(cue) }
        }
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onAdd).heightIn(min = 48.dp).padding(start = Edge + gutter, end = Edge),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.width(SpineWidth))
            Text(stringResource(R.string.add_cue), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun CueRow(alarm: Alarm, cue: Cue, time: String?, timeStyle: TextStyle, gutter: Dp, above: Link?, below: Link?, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .spine(gutter, above, below, MaterialTheme.colorScheme.surface)
            .heightIn(min = 48.dp)
            .padding(horizontal = Edge, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (time == null) Spacer(Modifier.width(gutter)) else Text(time, style = timeStyle, modifier = Modifier.width(gutter))
        Spacer(Modifier.width(SpineWidth))
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(cue.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (alarm.cueProblems(cue).isNotEmpty()) {
                Text(stringResource(R.string.dismissal_needs_ringing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        Text(formatOffset(LocalContext.current, cue), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The moment the alarm rings. Its card opens over the time and the spine, so that its settings get the whole width. */
@Composable
private fun RingingStep(
    alarm: Alarm,
    time: String,
    timeStyle: TextStyle,
    gutter: Dp,
    above: Link?,
    below: Link?,
    update: ((Alarm) -> Alarm) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var open by rememberSaveable { mutableStateOf(false) }
    val opening by animateFloatAsState(if (open) 1f else 0f)
    var headerHeight by remember { mutableFloatStateOf(0f) }
    val container = if (alarm.silent) colors.surfaceContainerHigh else colors.secondaryContainer
    val dot = if (alarm.silent) colors.outline else colors.primary

    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val x = (Edge + gutter + SpineWidth / 2).toPx()
                val middle = CardMargin.toPx() + headerHeight / 2
                if (above != null) link(above, x, 0f, middle, colors.primary, colors.outline)
                if (below != null) link(below, x, middle, size.height, colors.primary, colors.outline)
                val left = (Edge + (gutter + SpineWidth) * (1 - opening)).toPx() - 8.dp.toPx() * opening
                val right = size.width - Edge.toPx() + 8.dp.toPx() * opening
                drawRoundRect(container, Offset(left, CardMargin.toPx()), Size(right - left, size.height - CardMargin.toPx() * 2), CornerRadius(16.dp.toPx()))
                drawCircle(dot, 10.dp.toPx(), Offset(x, middle))
            }
            .padding(vertical = CardMargin)
            .animateContentSize(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { open = !open }
                .semantics { if (open) collapse { open = false; true } else expand { open = true; true } }
                .onSizeChanged { headerHeight = it.height.toFloat() }
                .heightIn(min = 64.dp)
                .padding(horizontal = Edge, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(time, style = timeStyle, fontWeight = FontWeight.Medium, color = if (alarm.silent) colors.onSurfaceVariant else colors.primary, modifier = Modifier.width(gutter))
            Column(Modifier.weight(1f).padding(start = SpineWidth + 16.dp)) {
                Text(
                    stringResource(if (alarm.silent) R.string.silent else R.string.alarm_rings),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSecondaryContainer,
                )
                val summary = ringingSummary(alarm)
                if (!open && summary != null) Text(summary, style = MaterialTheme.typography.bodySmall, color = colors.onSecondaryContainer)
            }
            Icon(Icons.Filled.ExpandMore, contentDescription = null, tint = colors.onSecondaryContainer, modifier = Modifier.padding(end = 12.dp).rotate(180 * opening))
        }
        if (open) RingingSettings(alarm, update)
    }
}

@Composable
private fun ringingSummary(alarm: Alarm): String? {
    if (alarm.silent) return null
    val context = LocalContext.current
    return listOfNotNull(
        alarm.soundTitle,
        if (alarm.fadeInSeconds > 0) stringResource(R.string.summary_fade_in, formatSeconds(context, alarm.fadeInSeconds)) else null,
        stringResource(R.string.summary_snooze, formatDuration(context, alarm.snoozeMinutes)),
    ).joinToString(" · ")
}

/** Draws the line that links a step to the previous and next ones, and the step's mark, hollowed with [mark]. */
@Composable
private fun Modifier.spine(gutter: Dp, above: Link?, below: Link?, mark: Color? = null): Modifier {
    val solid = MaterialTheme.colorScheme.primary
    val dashed = MaterialTheme.colorScheme.outline
    return drawBehind {
        val x = (Edge + gutter + SpineWidth / 2).toPx()
        val middle = size.height / 2
        if (above != null) link(above, x, 0f, middle, solid, dashed)
        if (below != null) link(below, x, middle, size.height, solid, dashed)
        if (mark != null) {
            drawCircle(mark, 6.dp.toPx(), Offset(x, middle))
            drawCircle(solid, 5.dp.toPx(), Offset(x, middle), style = Stroke(2.dp.toPx()))
        }
    }
}

private fun DrawScope.link(link: Link, x: Float, from: Float, to: Float, solid: Color, dashed: Color) {
    val width = 2.dp.toPx()
    when (link) {
        Link.SOLID -> drawLine(solid.copy(alpha = 0.5f), Offset(x, from), Offset(x, to), width)
        Link.DASHED -> drawLine(dashed, Offset(x, from), Offset(x, to), width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
    }
}
