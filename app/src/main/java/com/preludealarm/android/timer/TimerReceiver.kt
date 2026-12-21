package com.preludealarm.android.timer

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.net.toUri
import com.preludealarm.android.app
import kotlinx.coroutines.launch

class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.data?.lastPathSegment?.toLongOrNull() ?: return
        // Keeps the CPU awake until the ringing service takes its own wake lock.
        context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "prelude:receiver")
            .acquire(10_000)
        val timers = context.app.timers
        val pending = goAsync()
        context.app.scope.launch {
            try {
                when (intent.action) {
                    ACTION_RECONCILE -> timers.reconcile()
                    ACTION_PAUSE -> timers.pause(id)
                    ACTION_RESUME -> timers.resume(id)
                    ACTION_RESTART -> timers.restart(id)
                    ACTION_ADD_MINUTE -> timers.addMinute(id)
                    ACTION_REMOVE -> timers.remove(id)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_RECONCILE = "com.preludealarm.android.TIMER_RECONCILE"
        const val ACTION_PAUSE = "com.preludealarm.android.TIMER_PAUSE"
        const val ACTION_RESUME = "com.preludealarm.android.TIMER_RESUME"
        const val ACTION_RESTART = "com.preludealarm.android.TIMER_RESTART"
        const val ACTION_ADD_MINUTE = "com.preludealarm.android.TIMER_ADD_MINUTE"
        const val ACTION_REMOVE = "com.preludealarm.android.TIMER_REMOVE"

        /** One distinct PendingIntent per action and timer. */
        fun intent(context: Context, action: String, timerId: Long): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, TimerReceiver::class.java).setAction(action).setData("prelude://$action/$timerId".toUri()),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
