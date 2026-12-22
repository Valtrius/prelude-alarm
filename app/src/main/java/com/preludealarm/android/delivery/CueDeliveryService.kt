package com.preludealarm.android.delivery

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.preludealarm.android.app
import com.preludealarm.android.notify.Notifications
import com.preludealarm.android.notify.startForegroundExempted
import kotlinx.coroutines.launch

/** Briefly runs in the foreground to publish due cues, then lets the phone sleep again. */
class CueDeliveryService : LifecycleService() {
    private var deliveries = 0
    private var lastStartId = 0

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        lastStartId = startId
        startForegroundExempted(Notifications.ID_DELIVERY, Notifications.delivery(this))
        deliveries++
        lifecycleScope.launch { deliver() }
        return START_NOT_STICKY
    }

    private suspend fun deliver() {
        val wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "prelude:delivery")
            .apply { acquire(3 * 60_000L) }
        try {
            app.cueDelivery.deliverDue()
        } finally {
            wakeLock.release()
            deliveries--
            // Keeps the service for a start request the system recorded but has not handed to onStartCommand yet.
            if (deliveries == 0) stopSelfResult(lastStartId)
        }
    }

    companion object {
        fun start(context: Context) {
            context.startForegroundService(Intent(context, CueDeliveryService::class.java))
        }
    }
}
