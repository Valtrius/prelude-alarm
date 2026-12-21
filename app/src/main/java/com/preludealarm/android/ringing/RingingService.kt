package com.preludealarm.android.ringing

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.preludealarm.android.app
import com.preludealarm.android.notify.Notifications
import com.preludealarm.android.notify.startForegroundExempted
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Rings for as long as something is [Ringing]. */
class RingingService : LifecycleService() {
    private lateinit var player: AlarmPlayer
    private lateinit var wakeLock: PowerManager.WakeLock

    private var current: Ringing? = null
    private var timeout: Job? = null
    private var lastStartId = 0

    override fun onCreate() {
        super.onCreate()
        player = AlarmPlayer(this, lifecycleScope)
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "prelude:ringing")
            .apply { acquire(2 * 60 * 60_000L) }
        // Must come before following the state, which may stop the service at once.
        enterForeground()
        // Not the collected value: onStartCommand may already have followed a newer one, which must not be stopped.
        lifecycleScope.launch { app.ringing.collect { follow(app.ringingNow) } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        lastStartId = startId
        // Every start was made with startForegroundService, even one that arrives after the service left the foreground.
        enterForeground()
        follow(app.ringingNow)
        return START_STICKY
    }

    private fun enterForeground() = startForegroundExempted(Notifications.ID_RINGING, Notifications.ringing(this, app.ringingNow))

    private fun follow(ringing: Ringing?) {
        val previous = current
        current = ringing
        if (ringing == null) {
            player.stop()
            timeout?.cancel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelfResult(lastStartId)
            return
        }
        if (ringing != previous) getSystemService(NotificationManager::class.java).notify(Notifications.ID_RINGING, Notifications.ringing(this, ringing))
        if (ringing.id != previous?.id) start(ringing)
    }

    private fun start(ringing: Ringing) {
        timeout?.cancel()
        player.start(ringing.sound)
        // The end of a timer is a wake-up of its own.
        if (ringing is Ringing.OfAlarm) {
            timeout = lifecycleScope.launch {
                delay(ringing.endsAt - System.currentTimeMillis())
                app.scheduler.ringTimedOut(ringing.ring.alarmId, ringing.ring.at)
            }
        }
    }

    override fun onDestroy() {
        player.stop()
        if (wakeLock.isHeld) wakeLock.release()
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) {
            context.startForegroundService(Intent(context, RingingService::class.java))
        }
    }
}
