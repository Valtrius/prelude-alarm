package com.preludealarm.android.ui.editor

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.key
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.preludealarm.android.R
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.EarlyRing
import com.preludealarm.android.model.RingingOptions
import com.preludealarm.android.model.cueProblems
import com.preludealarm.android.model.cueTime
import com.preludealarm.android.model.cuesInOrder
import com.preludealarm.android.model.earlyRingTime
import com.preludealarm.android.ui.Link
import com.preludealarm.android.ui.SpineWidth
import com.preludealarm.android.ui.StepMark
import com.preludealarm.android.ui.TimelineEdge
import com.preludealarm.android.ui.TimelineRow
import com.preludealarm.android.ui.branch
import com.preludealarm.android.ui.formatDuration
import com.preludealarm.android.ui.formatOffset
import com.preludealarm.android.ui.formatSeconds
import com.preludealarm.android.ui.formatTime
import com.preludealarm.android.ui.link
import com.preludealarm.android.ui.spine
import com.preludealarm.android.ui.timelineGutter
import com.preludealarm.android.ui.timelineTimeStyle
import java.time.LocalTime

private val CardMargin = 4.dp

/** The cues and early rings of an alarm around the moment it rings, in order, with what happens then, shown at first if [ringingOpen]. */
@Composable
fun CueTimeline(alarm: Alarm, ringingOpen: Boolean, onCue: (Cue) -> Unit, onAdd: () -> Unit, onAddEarlyRing: () -> EarlyRing?, update: ((Alarm) -> Alarm) -> Unit) {
    val context = LocalContext.current
    val cues = alarm.cuesInOrder().groupBy { it.anchor }
    val timed = cues[Anchor.ALARM_TIME].orEmpty()
    val untimed = listOf(Anchor.DISMISSAL to R.string.cue_at_dismissal, Anchor.MISSED to R.string.cue_if_missed).filter { (anchor) -> anchor in cues }
    val (before, after) = timed.partition { it.offsetMinutes < 0 }
    // Open early rings, with the minutes that place them: they keep it until they are closed, whatever is chosen meanwhile.
    var openRings by rememberSaveable { mutableStateOf(emptyMap<Long, Int>()) }
    val steps = (alarm.activeEarlyRings.map { Step(openRings[it.id] ?: it.minutesBefore, ring = it) } + before.map { Step(-it.offsetMinutes, cue = it) })
        .sortedByDescending { it.minutesBefore }

    fun format(time: LocalTime) = formatTime(context, time.hour, time.minute)
    val gutter = timelineGutter((timed.map(alarm::cueTime) + alarm.activeEarlyRings.map(alarm::earlyRingTime) + alarm.time).map(::format))

    Column(Modifier.fillMaxWidth()) {
        steps.forEachIndexed { index, step ->
            val above = if (index == 0) null else Link.SOLID
            if (step.cue != null) CueRow(alarm, step.cue, format(alarm.cueTime(step.cue)), gutter, above, Link.SOLID) { onCue(step.cue) }
            if (step.ring != null) {
                key(step.ring.id) {
                    EarlyRingStep(
                        alarm = alarm,
                        ring = step.ring,
                        open = step.ring.id in openRings,
                        onOpen = { open -> openRings = if (open) openRings + (step.ring.id to step.ring.minutesBefore) else openRings - step.ring.id },
                        time = format(alarm.earlyRingTime(step.ring)),
                        gutter = gutter,
                        above = above,
                        update = update,
                    )
                }
            }
        }
        RingingStep(
            alarm = alarm,
            initiallyOpen = ringingOpen,
            time = format(alarm.time),
            gutter = gutter,
            above = if (steps.isEmpty()) null else Link.SOLID,
            below = if (after.isNotEmpty()) Link.SOLID else if (untimed.isNotEmpty()) Link.DASHED else null,
            update = update,
        )
        after.forEachIndexed { index, cue ->
            val below = if (index < after.lastIndex) Link.SOLID else if (untimed.isNotEmpty()) Link.DASHED else null
            CueRow(alarm, cue, format(alarm.cueTime(cue)), gutter, Link.SOLID, below) { onCue(cue) }
        }
        untimed.forEachIndexed { group, (anchor, title) ->
            val sent = cues.getValue(anchor)
            // An alarm is either dismissed or missed: with both, the second group leaves the spine before the first one.
            val onBranch = group > 0
            val alongBranch = group < untimed.lastIndex
            Text(
                stringResource(title),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (alongBranch) Modifier.branch(gutter, starts = true) else Modifier)
                    .spine(gutter, Link.DASHED, Link.DASHED, onBranch = onBranch)
                    .padding(start = TimelineEdge + gutter + SpineWidth, top = 12.dp),
            )
            sent.forEachIndexed { index, cue ->
                CueRow(alarm, cue, null, gutter, Link.DASHED, if (index < sent.lastIndex) Link.DASHED else null, onBranch, alongBranch) { onCue(cue) }
            }
        }
        AddRow(stringResource(R.string.add_cue), gutter, onAdd)
        if (!alarm.silent) {
            AddRow(stringResource(R.string.add_early_ring), gutter) {
                onAddEarlyRing()?.let { openRings = openRings + (it.id to it.minutesBefore) }
            }
        }
    }
}

/** A cue or an early ring that comes before the alarm. */
private class Step(val minutesBefore: Int, val cue: Cue? = null, val ring: EarlyRing? = null)

@Composable
private fun AddRow(text: String, gutter: Dp, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(start = TimelineEdge + gutter, end = TimelineEdge),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.width(SpineWidth))
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun CueRow(
    alarm: Alarm,
    cue: Cue,
    time: String?,
    gutter: Dp,
    above: Link?,
    below: Link?,
    onBranch: Boolean = false,
    alongBranch: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val modifier = Modifier.clickable(onClick = onClick).then(if (alongBranch) Modifier.branch(gutter, starts = false) else Modifier)
    TimelineRow(time, gutter, above, below, StepMark(colors.primary, fill = colors.surface), modifier, onBranch = onBranch) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(cue.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (alarm.cueProblems(cue).isNotEmpty()) {
                Text(stringResource(R.string.cue_needs_ringing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        Text(formatOffset(LocalContext.current, cue), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EarlyRingStep(
    alarm: Alarm,
    ring: EarlyRing,
    open: Boolean,
    onOpen: (Boolean) -> Unit,
    time: String,
    gutter: Dp,
    above: Link?,
    update: ((Alarm) -> Alarm) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val before = stringResource(R.string.offset_before, formatDuration(LocalContext.current, ring.minutesBefore))
    CardStep(
        title = stringResource(R.string.early_ring),
        summary = (listOf(before) + optionsSummary(ring.options)).joinToString(" · "),
        look = CardLook(container = colors.surfaceContainerHigh, content = colors.onSurface, dot = colors.primary, dotRadius = 7.dp, time = colors.onSurface, weight = FontWeight.Normal),
        open = open,
        onOpen = onOpen,
        time = time,
        gutter = gutter,
        above = above,
        below = Link.SOLID,
    ) {
        EarlyRingSettings(
            ring = ring,
            taken = alarm.earlyRings.filter { it.id != ring.id }.mapTo(mutableSetOf()) { it.minutesBefore },
            update = { change -> update { edited -> edited.copy(earlyRings = edited.earlyRings.map { if (it.id == ring.id) change(it) else it }) } },
            onDelete = { update { edited -> edited.copy(earlyRings = edited.earlyRings.filterNot { it.id == ring.id }) } },
        )
    }
}

@Composable
private fun RingingStep(
    alarm: Alarm,
    initiallyOpen: Boolean,
    time: String,
    gutter: Dp,
    above: Link?,
    below: Link?,
    update: ((Alarm) -> Alarm) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var open by rememberSaveable { mutableStateOf(initiallyOpen) }
    CardStep(
        title = stringResource(if (alarm.silent) R.string.silent else R.string.alarm_rings),
        summary = ringingSummary(alarm),
        look = CardLook(
            container = if (alarm.silent) colors.surfaceContainerHigh else colors.secondaryContainer,
            content = colors.onSecondaryContainer,
            dot = if (alarm.silent) colors.outline else colors.primary,
            dotRadius = 10.dp,
            time = if (alarm.silent) colors.onSurfaceVariant else colors.primary,
            weight = FontWeight.Medium,
        ),
        open = open,
        onOpen = { open = it },
        time = time,
        gutter = gutter,
        above = above,
        below = below,
    ) { RingingSettings(alarm, update) }
}

private class CardLook(val container: Color, val content: Color, val dot: Color, val dotRadius: Dp, val time: Color, val weight: FontWeight)

/** A moment that rings. Its card opens over the time and the spine, so that its settings get the whole width. */
@Composable
private fun CardStep(
    title: String,
    summary: String?,
    look: CardLook,
    open: Boolean,
    onOpen: (Boolean) -> Unit,
    time: String,
    gutter: Dp,
    above: Link?,
    below: Link?,
    settings: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val opening by animateFloatAsState(if (open) 1f else 0f)
    var headerHeight by remember { mutableFloatStateOf(0f) }

    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val x = (TimelineEdge + gutter + SpineWidth / 2).toPx()
                val middle = CardMargin.toPx() + headerHeight / 2
                if (above != null) link(above, x, 0f, middle, colors.primary, colors.outline)
                if (below != null) link(below, x, middle, size.height, colors.primary, colors.outline)
                val left = (TimelineEdge + (gutter + SpineWidth) * (1 - opening)).toPx() - 8.dp.toPx() * opening
                val right = size.width - TimelineEdge.toPx() + 8.dp.toPx() * opening
                drawRoundRect(look.container, Offset(left, CardMargin.toPx()), Size(right - left, size.height - CardMargin.toPx() * 2), CornerRadius(16.dp.toPx()))
                drawCircle(look.dot, look.dotRadius.toPx(), Offset(x, middle))
            }
            .padding(vertical = CardMargin)
            .animateContentSize(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onOpen(!open) }
                .semantics { if (open) collapse { onOpen(false); true } else expand { onOpen(true); true } }
                .onSizeChanged { headerHeight = it.height.toFloat() }
                .heightIn(min = 64.dp)
                .padding(horizontal = TimelineEdge, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(time, style = timelineTimeStyle, fontWeight = look.weight, color = look.time, modifier = Modifier.width(gutter))
            Column(Modifier.weight(1f).padding(start = SpineWidth + 16.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = look.weight, color = look.content)
                if (!open && summary != null) Text(summary, style = MaterialTheme.typography.bodySmall, color = look.content)
            }
            Icon(Icons.Filled.ExpandMore, contentDescription = null, tint = look.content, modifier = Modifier.padding(end = 12.dp).rotate(180 * opening))
        }
        if (open) settings()
    }
}

@Composable
private fun ringingSummary(alarm: Alarm): String? {
    if (alarm.silent) return null
    val check = if (alarm.wakeUpCheckMinutes > 0) stringResource(R.string.summary_wake_up_check, formatDuration(LocalContext.current, alarm.wakeUpCheckMinutes)) else null
    return (optionsSummary(alarm.ringingOptions) + listOfNotNull(check)).joinToString(" · ")
}

@Composable
private fun optionsSummary(options: RingingOptions): List<String> {
    val context = LocalContext.current
    return listOfNotNull(
        options.soundTitle?.let(::shortened),
        if (options.fadeInSeconds > 0) stringResource(R.string.summary_fade_in, formatSeconds(context, options.fadeInSeconds)) else null,
        stringResource(R.string.summary_snooze, formatDuration(context, options.snoozeMinutes)),
    )
}

/** A file name can be long enough to push the rest of the summary several lines down. */
private fun shortened(name: String): String =
    if (name.length <= MAX_SOUND_LENGTH) name else name.take(MAX_SOUND_LENGTH - 1).trimEnd { it.isWhitespace() || it.isHighSurrogate() } + "…"

private const val MAX_SOUND_LENGTH = 24
