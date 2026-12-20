package com.preludealarm.android.schedule

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.preludealarm.android.model.RingState
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.ui.MainActivity

/**
 * Mirrors the scheduler state into AlarmManager. Ringing occurrences and snoozes use alarm clocks,
 * which Doze never delays; silent occurrences and cue delivery use exact while-idle alarms so they
 * don't show up as the phone's next alarm.
 */
object SystemAlarms {
    // USE_EXACT_ALARM is granted at install and cannot be revoked.
    @SuppressLint("MissingPermission")
    fun sync(context: Context, state: SchedulerState, now: Long) {
        val manager = context.getSystemService(AlarmManager::class.java)
        state.alarms.forEach { alarm ->
            val tick = AlarmReceiver.intent(context, AlarmReceiver.ACTION_TICK, alarm.id)
            val occurrence = state.occurrence(alarm.id)
            when {
                occurrence == null -> manager.cancel(tick)
                alarm.silent -> manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, occurrence.alarmTime, tick)
                else -> manager.setAlarmClock(AlarmManager.AlarmClockInfo(occurrence.alarmTime, showApp(context)), tick)
            }

            val snoozeEnd = AlarmReceiver.intent(context, AlarmReceiver.ACTION_SNOOZE_END, alarm.id)
            val ring = state.ring(alarm.id)
            if (ring?.state == RingState.SNOOZED) {
                manager.setAlarmClock(AlarmManager.AlarmClockInfo(ring.at, showApp(context)), snoozeEnd)
            } else {
                manager.cancel(snoozeEnd)
            }
        }

        val deliver = AlarmReceiver.intent(context, AlarmReceiver.ACTION_DELIVER, 0)
        val nextAttempt = state.jobs.minOfOrNull { it.nextAttemptAt }
        if (nextAttempt == null) {
            manager.cancel(deliver)
        } else {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, maxOf(nextAttempt, now), deliver)
        }
    }

    fun cancel(context: Context, alarmId: Long) {
        val manager = context.getSystemService(AlarmManager::class.java)
        manager.cancel(AlarmReceiver.intent(context, AlarmReceiver.ACTION_TICK, alarmId))
        manager.cancel(AlarmReceiver.intent(context, AlarmReceiver.ACTION_SNOOZE_END, alarmId))
    }

    private fun showApp(context: Context): PendingIntent =
        PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
}
