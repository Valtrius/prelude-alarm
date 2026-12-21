package com.preludealarm.android.ringing

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.preludealarm.android.app
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Ring
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.notify.Notifications
import com.preludealarm.android.notify.startForegroundExempted
import com.preludealarm.android.schedule.Planner
import com.preludealarm.android.timer.Timer
import com.preludealarm.android.timer.TimerState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Rings the occurrence or, when there is none, the timer that is ringing, and stops when nothing is. */
class RingingService : LifecycleService() {
    private lateinit var player: AlarmPlayer
    private lateinit var wakeLock: PowerManager.WakeLock

    /** The [Ring] or [Timer] being rung. */
    private var current: Any? = null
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
        lifecycleScope.launch {
            combine(app.scheduler.state, app.timers.state, ::Pair).collect { (alarms, timers) -> follow(alarms, timers) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        lastStartId = startId
        // Every start was made with startForegroundService, even one that arrives after the service left the foreground.
        enterForeground()
        follow(app.scheduler.state.value, app.timers.state.value)
        return START_STICKY
    }

    private fun enterForeground() {
        val state = app.scheduler.state.value
        val ring = state.ringing
        val timer = app.timers.state.value.ringing
        val notification = if (ring == null && timer != null) {
            Notifications.ringingTimer(this, timer)
        } else {
            Notifications.ringing(this, ring?.let { state.alarm(it.alarmId) }, ring)
        }
        startForegroundExempted(Notifications.ID_RINGING, notification)
    }

    private fun follow(alarms: SchedulerState, timers: TimerState) {
        val ring = alarms.ringing
        val alarm = ring?.let { alarms.alarm(it.alarmId) }
        val timer = timers.ringing
        when {
            ring != null && alarm != null -> switchTo(ring) { ring(ring, alarm) }
            timer != null -> switchTo(timer) { ring(timer) }
            else -> {
                player.stop()
                timeout?.cancel()
                current = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelfResult(lastStartId)
            }
        }
    }

    private fun switchTo(ringing: Any, start: () -> Unit) {
        if (ringing == current) return
        current = ringing
        timeout?.cancel()
        start()
    }

    private fun ring(ring: Ring, alarm: Alarm) {
        player.start(alarm.soundUri, alarm.vibrate, alarm.fadeInSeconds)
        show(Notifications.ringing(this, alarm, ring))
        timeout = lifecycleScope.launch {
            delay(ring.at + alarm.ringMinutes * Planner.MINUTE - System.currentTimeMillis())
            app.scheduler.ringTimedOut(ring.alarmId, ring.at)
        }
    }

    private fun ring(timer: Timer) {
        player.start(soundUri = null, vibrate = true, fadeInSeconds = 0)
        show(Notifications.ringingTimer(this, timer))
    }

    private fun show(notification: Notification) {
        getSystemService(NotificationManager::class.java).notify(Notifications.ID_RINGING, notification)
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
