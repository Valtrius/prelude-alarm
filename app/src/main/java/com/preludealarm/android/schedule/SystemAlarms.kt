package com.preludealarm.android.schedule

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.preludealarm.android.ui.MainActivity

/** Registers the scheduler's wake-ups with AlarmManager. */
object SystemAlarms {
    /** Registers [current] and cancels those of [previous] that are gone. */
    // USE_EXACT_ALARM is granted at install and cannot be revoked.
    @SuppressLint("MissingPermission")
    fun sync(context: Context, previous: List<WakeUp>, current: List<WakeUp>) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val kept = current.map { it.action to it.alarmId }
        previous.filterNot { it.action to it.alarmId in kept }.forEach { manager.cancel(AlarmReceiver.intent(context, it.action, it.alarmId)) }
        current.forEach { wakeUp ->
            val intent = AlarmReceiver.intent(context, wakeUp.action, wakeUp.alarmId)
            if (wakeUp.rings) {
                manager.setAlarmClock(AlarmManager.AlarmClockInfo(wakeUp.at, showApp(context)), intent)
            } else {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, wakeUp.at, intent)
            }
        }
    }

    private fun showApp(context: Context): PendingIntent =
        PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
}
