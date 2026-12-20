package com.preludealarm.android.ringing

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.preludealarm.android.app
import com.preludealarm.android.model.Ring
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.notify.Notifications
import com.preludealarm.android.notify.startForegroundExempted
import com.preludealarm.android.schedule.Planner
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Rings the occurrence that is ringing in the scheduler state, and stops when there is none. */
class RingingService : LifecycleService() {
    private lateinit var player: AlarmPlayer
    private lateinit var wakeLock: PowerManager.WakeLock
    private var current: Ring? = null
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
        lifecycleScope.launch { app.scheduler.state.collect(::follow) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        lastStartId = startId
        // Every start was made with startForegroundService, even one that arrives after the service left the foreground.
        enterForeground()
        follow(app.scheduler.state.value)
        return START_STICKY
    }

    private fun enterForeground() {
        val state = app.scheduler.state.value
        val ring = state.ringing
        startForegroundExempted(Notifications.ID_RINGING, Notifications.ringing(this, ring?.let { state.alarm(it.alarmId) }, ring))
    }

    private fun follow(state: SchedulerState) {
        val ring = state.ringing
        val alarm = ring?.let { state.alarm(it.alarmId) }
        if (ring == null || alarm == null) {
            player.stop()
            timeout?.cancel()
            current = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelfResult(lastStartId)
            return
        }
        if (ring == current) return
        current = ring
        player.start(alarm)
        getSystemService(NotificationManager::class.java).notify(Notifications.ID_RINGING, Notifications.ringing(this, alarm, ring))
        timeout?.cancel()
        timeout = lifecycleScope.launch {
            delay(ring.at + alarm.ringMinutes * Planner.MINUTE - System.currentTimeMillis())
            app.scheduler.ringTimedOut(ring.alarmId, ring.at)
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
