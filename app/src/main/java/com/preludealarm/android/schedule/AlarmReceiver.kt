package com.preludealarm.android.schedule

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.os.PowerManager
import com.preludealarm.android.app
import com.preludealarm.android.delivery.CueDeliveryService
import com.preludealarm.android.delivery.WakeUpConfirmationService
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.data?.lastPathSegment?.toLongOrNull() ?: 0
        // Keeps the CPU awake until a service started from here takes its own wake lock.
        context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "prelude:receiver")
            .acquire(10_000)
        if (intent.action == ACTION_DELIVER) {
            CueDeliveryService.start(context)
            return
        }
        if (intent.action == ACTION_LISTEN) {
            if (context.app.settings.state.value.isConnectionConfigured) WakeUpConfirmationService.start(context)
            return
        }
        val scheduler = context.app.scheduler
        val pending = goAsync()
        context.app.scope.launch {
            try {
                when (intent.action) {
                    ACTION_TICK, ACTION_EARLY_RING, ACTION_SNOOZE_END, ACTION_RING_END, ACTION_CHECK, ACTION_CHECK_END -> scheduler.reconcile()
                    ACTION_SNOOZE -> scheduler.snooze(alarmId)
                    ACTION_DISMISS -> scheduler.dismiss(alarmId)
                    ACTION_UP -> scheduler.confirmUp()
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_TICK = "com.preludealarm.android.TICK"
        const val ACTION_EARLY_RING = "com.preludealarm.android.EARLY_RING"
        const val ACTION_SNOOZE_END = "com.preludealarm.android.SNOOZE_END"
        const val ACTION_RING_END = "com.preludealarm.android.RING_END"
        const val ACTION_LISTEN = "com.preludealarm.android.LISTEN"
        const val ACTION_CHECK = "com.preludealarm.android.CHECK"
        const val ACTION_CHECK_END = "com.preludealarm.android.CHECK_END"
        const val ACTION_DELIVER = "com.preludealarm.android.DELIVER"
        const val ACTION_SNOOZE = "com.preludealarm.android.SNOOZE"
        const val ACTION_DISMISS = "com.preludealarm.android.DISMISS"
        const val ACTION_UP = "com.preludealarm.android.UP"

        /** One distinct PendingIntent per action and alarm, so each can be replaced or cancelled alone. */
        fun intent(context: Context, action: String, alarmId: Long): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, AlarmReceiver::class.java).setAction(action).setData("prelude://$action/$alarmId".toUri()),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
