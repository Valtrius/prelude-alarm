package com.preludealarm.android.ui.alarms

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.cuesInOrder

/**
 * Where cues stand on a line from 0 to 1. The alarm keeps the same place in every card: cues sent before it
 * are spread to scale, and the others follow at a regular pace since a dismissal has no known time.
 */
class CueStripLayout(alarm: Alarm) {
    private val cues = alarm.cuesInOrder()
    private val timed = cues.filter { it.anchor == Anchor.ALARM_TIME }
    private val earliest = timed.minOfOrNull { it.offsetMinutes } ?: 0

    val before: List<Float> = timed.filter { it.offsetMinutes < 0 }
        .map { (ALARM * (1 - it.offsetMinutes.toFloat() / earliest)).coerceAtMost(ALARM - MIN_GAP) }

    private val following = cues.size - before.size
    private val pace = if (following == 0) 0f else minOf(MAX_PACE, (1 - ALARM) / following)

    /** Cues sent at a known time from the alarm time on, then at the dismissal. */
    val after: List<Float> = List(timed.size - before.size) { ALARM + pace * (it + 1) }
    val dismissal: List<Float> = List(cues.size - timed.size) { ALARM + pace * (after.size + it + 1) }

    companion object {
        const val ALARM = 0.7f
        const val MIN_GAP = 0.06f
        private const val MAX_PACE = 0.1f
    }
}

/** The timeline of an alarm's cues in miniature. */
@Composable
fun CueStrip(alarm: Alarm, active: Boolean, background: Color, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val accent = if (active) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.7f)
    val alarmColor = if (alarm.silent) colors.outline else accent
    val layout = CueStripLayout(alarm)
    Canvas(modifier.fillMaxWidth().height(12.dp)) {
        val inset = 6.dp.toPx()
        val y = size.height / 2
        fun point(position: Float) = Offset(inset + position * (size.width - 2 * inset), y)
        val line = 2.dp.toPx()
        drawLine(colors.outlineVariant, point(0f), point(1f), 1.dp.toPx())
        val lastTimed = layout.after.lastOrNull() ?: CueStripLayout.ALARM
        drawLine(accent.copy(alpha = 0.5f), point(layout.before.firstOrNull() ?: CueStripLayout.ALARM), point(lastTimed), line)
        layout.dismissal.lastOrNull()?.let {
            drawLine(colors.outline, point(lastTimed), point(it), line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
        }
        (layout.before + layout.after + layout.dismissal).forEach {
            drawCircle(background, 4.dp.toPx(), point(it))
            drawCircle(accent, 3.dp.toPx(), point(it), style = Stroke(line))
        }
        drawCircle(alarmColor, 6.dp.toPx(), point(CueStripLayout.ALARM))
    }
}
