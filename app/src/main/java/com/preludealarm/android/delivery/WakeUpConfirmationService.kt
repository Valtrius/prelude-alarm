package com.preludealarm.android.delivery

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.preludealarm.android.app
import com.preludealarm.android.notify.Notifications
import com.preludealarm.android.notify.startForegroundExempted
import com.preludealarm.android.schedule.Planner
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Listens to Home Assistant from shortly before the user is asked whether they are up until the wake-up check ends. */
class WakeUpConfirmationService : LifecycleService() {
    private var listening: Job? = null
    private var lastStartId = 0

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        lastStartId = startId
        startForegroundExempted(Notifications.ID_LISTENING, Notifications.listening(this))
        if (listening?.isActive != true) listening = lifecycleScope.launch { listen() }
        return START_STICKY
    }

    private suspend fun listen() {
        val wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "prelude:listening")
            .apply { acquire(Planner.LISTENING_AHEAD + Planner.ANSWER_TIME + Planner.MINUTE) }
        val confirmations = lifecycleScope.launch { app.wakeUpConfirmations.listen() }
        try {
            // A check that replaces this one is listened to in its turn.
            app.scheduler.state.first { state -> state.wakeUpCheck.let { it == null || it.askAt - Planner.LISTENING_AHEAD > app.scheduler.now() + Planner.TOLERANCE } }
        } finally {
            confirmations.cancel()
            if (wakeLock.isHeld) wakeLock.release()
        }
        stopSelfResult(lastStartId)
    }

    companion object {
        fun start(context: Context) {
            context.startForegroundService(Intent(context, WakeUpConfirmationService::class.java))
        }
    }
}
