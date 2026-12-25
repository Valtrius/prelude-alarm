package com.preludealarm.android.ringing

import android.content.Context
import androidx.annotation.StringRes
import com.preludealarm.android.BuildConfig
import com.preludealarm.android.R
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Ring
import com.preludealarm.android.model.RingingOptions
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.timer.Timer
import com.preludealarm.android.timer.TimerState
import com.preludealarm.android.ui.formatDuration

/** What the phone rings for, and how. */
sealed interface Ringing {
    /** Stays the same until it stops, even if what rings is edited meanwhile. */
    val id: Id
    val label: String
    val sound: Sound

    /** The last one ends it for good. */
    val actions: List<RingingAction>

    data class OfAlarm(val alarm: Alarm, val ring: Ring) : Ringing {
        private val early = alarm.earlyRings.firstOrNull { it.id == ring.earlyRingId }
        val options: RingingOptions get() = early?.options ?: alarm.ringingOptions

        /** When it was set for, before any snooze. */
        val setFor: Long get() = ring.alarmTime - (early?.minutesBefore ?: 0) * 60_000L

        override val id get() = Id(alarm.id, ring.at, timer = false)
        override val label get() = alarm.label
        override val sound get() = Sound(options.soundUri, options.vibrate, options.fadeInSeconds)
        override val actions get() = listOf(RingingAction.SNOOZE, RingingAction.DISMISS)
    }

    data class OfTimer(val timer: Timer) : Ringing {
        override val id get() = Id(timer.id, timer.endsAt, timer = true)
        override val label get() = timer.label
        // From AOSP DeskClock, Apache License 2.0.
        override val sound get() = Sound(timer.sound?.uri, vibrate = true, fadeInSeconds = 0, fallback = "android.resource://${BuildConfig.APPLICATION_ID}/${R.raw.timer_expire}")
        override val actions get() = listOf(RingingAction.ADD_MINUTE, RingingAction.RESTART, RingingAction.STOP)
    }

    /** The name of an action, with how long it lasts for a snooze. */
    fun name(action: RingingAction, context: Context): String {
        val name = context.getString(action.label)
        return if (action == RingingAction.SNOOZE && this is OfAlarm) "$name · ${formatDuration(context, options.snoozeMinutes)}" else name
    }

    data class Id(val of: Long, val since: Long, val timer: Boolean)

    /** Its [fallback] is what plays instead of the default alarm sound when there is no [uri], or when it cannot be played. */
    data class Sound(val uri: String?, val vibrate: Boolean, val fadeInSeconds: Int, val fallback: String? = null)
}

enum class RingingAction(@StringRes val label: Int) {
    SNOOZE(R.string.snooze),
    DISMISS(R.string.dismiss),
    ADD_MINUTE(R.string.add_minute),
    RESTART(R.string.restart),
    STOP(R.string.stop),
}

/** Only one thing rings at a time: a timer waits for the alarm to stop. */
fun ringing(alarms: SchedulerState, timers: TimerState): Ringing? {
    val ring = alarms.ringing
    val alarm = ring?.let { alarms.alarm(it.alarmId) }
    return if (alarm != null) Ringing.OfAlarm(alarm, ring) else timers.ringing?.let(Ringing::OfTimer)
}
