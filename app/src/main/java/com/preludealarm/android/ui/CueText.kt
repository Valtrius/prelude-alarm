package com.preludealarm.android.ui

import android.content.Context
import com.preludealarm.android.R
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.cueTime
import com.preludealarm.android.model.cuesInOrder
import kotlin.math.abs

/** When a cue is sent, in full, such as "45 min before alarm time". */
fun formatCueMoment(context: Context, anchor: Anchor, offsetMinutes: Int): String {
    val offset = formatDuration(context, abs(offsetMinutes))
    return when {
        anchor == Anchor.DISMISSAL && offsetMinutes == 0 -> context.getString(R.string.cue_at_dismissal)
        anchor == Anchor.DISMISSAL -> context.getString(R.string.cue_after_dismissal, offset)
        anchor == Anchor.MISSED && offsetMinutes == 0 -> context.getString(R.string.cue_if_missed)
        anchor == Anchor.MISSED -> context.getString(R.string.cue_after_missed, offset)
        offsetMinutes == 0 -> context.getString(R.string.cue_at_alarm_time)
        offsetMinutes < 0 -> context.getString(R.string.cue_before_alarm_time, offset)
        else -> context.getString(R.string.cue_after_alarm_time, offset)
    }
}

/** The offset of a cue shown next to its anchor, such as "45 min before". */
fun formatOffset(context: Context, cue: Cue): String {
    val offset = formatDuration(context, abs(cue.offsetMinutes))
    return when {
        cue.offsetMinutes < 0 -> context.getString(R.string.offset_before, offset)
        cue.offsetMinutes > 0 -> context.getString(R.string.offset_after, offset)
        cue.anchor == Anchor.ALARM_TIME -> context.getString(R.string.offset_on_time)
        else -> context.getString(R.string.offset_at_once)
    }
}

/** The first cue of an alarm and how many follow; null without cues. */
fun summarizeCues(context: Context, alarm: Alarm): String? {
    val cues = alarm.cuesInOrder()
    val first = cues.firstOrNull() ?: return null
    val sent = when {
        first.anchor == Anchor.ALARM_TIME -> alarm.cueTime(first).let { context.getString(R.string.first_cue_at, first.name, formatTime(context, it.hour, it.minute)) }
        first.offsetMinutes == 0 -> context.getString(if (first.anchor == Anchor.MISSED) R.string.first_cue_if_missed else R.string.first_cue_at_dismissal, first.name)
        else -> "${first.name} ${formatCueMoment(context, first.anchor, first.offsetMinutes)}"
    }
    val others = cues.size - 1
    return if (others == 0) sent else context.resources.getQuantityString(R.plurals.first_cue_and_others, others, sent, others)
}
