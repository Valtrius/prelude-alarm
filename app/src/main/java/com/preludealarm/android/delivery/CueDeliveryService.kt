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
    private var running = false
    private var requested = false
    private var lastStartId = 0

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        lastStartId = startId
        startForegroundExempted(Notifications.ID_DELIVERY, Notifications.delivery(this))
        requested = true
        if (!running) {
            running = true
            lifecycleScope.launch { deliver() }
        }
        return START_NOT_STICKY
    }

    private suspend fun deliver() {
        val wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "prelude:delivery")
            .apply { acquire(3 * 60_000L) }
        try {
            while (requested) {
                requested = false
                while (true) {
                    val due = app.scheduler.claimDue()
                    if (due.isEmpty()) break
                    val (delivered, failure) = app.cueSender.publish(due)
                    app.scheduler.reportDelivery(due, delivered, failure)
                    if (delivered.size < due.size) break
                    // The broker is reachable, which it may not have been when the cues changed.
                    app.scope.launch { app.cueAnnouncer.sync() }
                }
            }
        } finally {
            wakeLock.release()
            running = false
            // Keeps the service for a start request the system recorded but has not handed to onStartCommand yet.
            stopSelfResult(lastStartId)
        }
    }

    companion object {
        fun start(context: Context) {
            context.startForegroundService(Intent(context, CueDeliveryService::class.java))
        }
    }
}
