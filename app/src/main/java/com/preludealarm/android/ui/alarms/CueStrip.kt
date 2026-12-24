package com.preludealarm.android.ui.alarms

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.cuesInOrder
import com.preludealarm.android.ui.drawDashed

/**
 * Where cues and early rings stand on a line from 0 to 1. The alarm keeps the same place in every card: what comes before it
 * is spread to scale, and the others follow at a regular pace since their time is not known before the alarm rings.
 */
class CueStripLayout(alarm: Alarm) {
    private val cues = alarm.cuesInOrder()
    private val timed = cues.filter { it.anchor == Anchor.ALARM_TIME }
    private val earliest = maxOf(-(timed.minOfOrNull { it.offsetMinutes } ?: 0), alarm.activeEarlyRings.firstOrNull()?.minutesBefore ?: 0)

    private fun before(minutes: Int) = (ALARM * (1 - minutes.toFloat() / earliest)).coerceAtMost(ALARM - MIN_GAP)

    val before: List<Float> = timed.filter { it.offsetMinutes < 0 }.map { before(-it.offsetMinutes) }
    val earlyRings: List<Float> = alarm.activeEarlyRings.map { before(it.minutesBefore) }

    private val following = cues.size - before.size
    private val pace = if (following == 0) 0f else minOf(MAX_PACE, (1 - ALARM) / following)

    private fun following(count: Int, skipped: Int) = List(count) { ALARM + pace * (skipped + it + 1) }

    /** Cues sent at a known time from the alarm time on, then at the dismissal, then those sent instead if the alarm is missed. */
    val after: List<Float> = following(timed.size - before.size, skipped = 0)
    val dismissal: List<Float> = following(cues.count { it.anchor == Anchor.DISMISSAL }, skipped = after.size)
    val missed: List<Float> = following(cues.count { it.anchor == Anchor.MISSED }, skipped = after.size + dismissal.size)

    companion object {
        const val ALARM = 0.7f
        const val MIN_GAP = 0.06f
        private const val MAX_PACE = 0.1f
    }
}

private val BranchGap = 10.dp
private val BranchCurve = 14.dp

/** The timeline of an alarm in miniature. */
@Composable
fun CueStrip(alarm: Alarm, active: Boolean, background: Color, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val accent = if (active) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.7f)
    val alarmColor = if (alarm.silent) colors.outline else accent
    val layout = CueStripLayout(alarm)
    val branches = layout.dismissal.isNotEmpty() && layout.missed.isNotEmpty()
    Canvas(modifier.fillMaxWidth().height(if (branches) 12.dp + BranchGap else 12.dp)) {
        val inset = 6.dp.toPx()
        fun point(position: Float) = Offset(inset + position * (size.width - 2 * inset), inset)
        fun branchPoint(position: Float) = point(position) + Offset(0f, if (branches) BranchGap.toPx() else 0f)
        val line = 2.dp.toPx()
        drawLine(colors.outlineVariant, point(0f), point(1f), 1.dp.toPx())
        val lastTimed = layout.after.lastOrNull() ?: CueStripLayout.ALARM
        drawLine(accent.copy(alpha = 0.5f), point((layout.before + layout.earlyRings + CueStripLayout.ALARM).min()), point(lastTimed), line)
        (listOf(lastTimed) + layout.dismissal.ifEmpty { layout.missed }).map(::point).zipWithNext().forEach { (from, to) -> drawDashed(from, to, colors.outline) }
        if (branches) {
            val start = point(lastTimed)
            val missed = layout.missed.map(::branchPoint)
            val end = minOf(start.x + BranchCurve.toPx(), missed.first().x)
            val branch = Path().apply {
                moveTo(start.x, start.y)
                cubicTo((start.x + end) / 2, start.y, (start.x + end) / 2, missed.first().y, end, missed.first().y)
                lineTo(missed.first().x, missed.first().y)
            }
            drawDashed(branch, colors.outline)
            missed.zipWithNext().forEach { (from, to) -> drawDashed(from, to, colors.outline) }
        }
        ((layout.before + layout.after + layout.dismissal).map(::point) + layout.missed.map(::branchPoint)).forEach {
            drawCircle(background, 4.dp.toPx(), it)
            drawCircle(accent, 3.dp.toPx(), it, style = Stroke(line))
        }
        layout.earlyRings.forEach {
            if (it in layout.before) {
                // A ring around a dot, for a cue sent as it rings.
                drawCircle(background, 6.dp.toPx(), point(it))
                drawCircle(accent, 5.dp.toPx(), point(it), style = Stroke(line))
                drawCircle(accent, 2.dp.toPx(), point(it))
            } else {
                drawCircle(background, 4.5.dp.toPx(), point(it))
                drawCircle(accent, 4.5.dp.toPx(), point(it))
            }
        }
        drawCircle(alarmColor, 6.dp.toPx(), point(CueStripLayout.ALARM))
    }
}
