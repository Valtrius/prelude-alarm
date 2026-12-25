package com.preludealarm.android.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import com.preludealarm.android.R
import com.preludealarm.android.model.CueJob
import com.preludealarm.android.model.RingState
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.ringing.Ringing
import com.preludealarm.android.ringing.RingingAction
import com.preludealarm.android.ringing.RingingActivity
import com.preludealarm.android.schedule.AlarmReceiver
import com.preludealarm.android.stopwatch.StopwatchReceiver
import com.preludealarm.android.stopwatch.StopwatchState
import com.preludealarm.android.timer.Timer
import com.preludealarm.android.timer.TimerPhase
import com.preludealarm.android.timer.TimerReceiver
import com.preludealarm.android.timer.TimerState
import com.preludealarm.android.ui.MainActivity
import com.preludealarm.android.ui.formatElapsed
import com.preludealarm.android.ui.formatRemaining
import com.preludealarm.android.ui.formatTime
import com.preludealarm.android.ui.labelOrDuration
import com.preludealarm.android.ui.timerName
import com.preludealarm.android.update.Release
import com.preludealarm.android.update.SkipReceiver

object Notifications {
    private const val CHANNEL_RINGING = "ringing"
    private const val CHANNEL_SNOOZED = "snoozed"
    private const val CHANNEL_WAKE_UP_CHECK = "wake_up_check"
    private const val CHANNEL_TIMERS = "timers"
    private const val CHANNEL_STOPWATCH = "stopwatch"
    private const val CHANNEL_DELIVERY = "delivery"
    private const val CHANNEL_PROBLEMS = "problems"
    private const val CHANNEL_UPDATES = "updates"

    const val ID_RINGING = 1
    const val ID_DELIVERY = 2
    private const val ID_UPDATE = 3
    private const val ID_STOPWATCH = 4
    private const val ID_UNSAVED = 5
    private const val ID_WAKE_UP_CHECK = 6
    const val ID_LISTENING = 7
    private const val SNOOZED_BASE = 10_000
    private const val MISSED_BASE = 20_000
    private const val TIMER_BASE = 30_000
    private const val FINISHED_TIMER_BASE = 40_000

    fun createChannels(context: Context) {
        val channels = listOf(
            NotificationChannel(CHANNEL_RINGING, context.getString(R.string.channel_ringing), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
            },
            NotificationChannel(CHANNEL_SNOOZED, context.getString(R.string.channel_snoozed), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CHANNEL_WAKE_UP_CHECK, context.getString(R.string.wake_up_check), NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) },
            NotificationChannel(CHANNEL_TIMERS, context.getString(R.string.channel_timers), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CHANNEL_STOPWATCH, context.getString(R.string.stopwatch), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CHANNEL_DELIVERY, context.getString(R.string.channel_delivery), NotificationManager.IMPORTANCE_MIN),
            NotificationChannel(CHANNEL_PROBLEMS, context.getString(R.string.channel_problems), NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CHANNEL_UPDATES, context.getString(R.string.updates), NotificationManager.IMPORTANCE_LOW),
        )
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(channels)
    }

    /** Without [ringing], stands in for a service that starts after the ringing stopped. */
    fun ringing(context: Context, ringing: Ringing?): Notification {
        val (title, text) = when (ringing) {
            is Ringing.OfAlarm -> formatTime(context, ringing.setFor) to ringing.label.ifBlank { null }
            is Ringing.OfTimer -> context.getString(R.string.timer_finished) to labelOrDuration(context, ringing.timer.asRecent)
            null -> context.getString(R.string.alarm) to null
        }
        val fullScreen = PendingIntent.getActivity(
            context, 0, Intent(context, RingingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_RINGING)
            .setSmallIcon(if (ringing is Ringing.OfTimer) R.drawable.ic_timer else R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(fullScreen)
            .setFullScreenIntent(fullScreen, true)
        ringing?.actions?.forEach { action -> intent(context, action, ringing.id.of)?.let { builder.addAction(0, ringing.name(action, context), it) } }
        return builder.build()
    }

    private fun intent(context: Context, action: RingingAction, id: Long): PendingIntent? = when (action) {
        RingingAction.SNOOZE -> AlarmReceiver.intent(context, AlarmReceiver.ACTION_SNOOZE, id)
        // Dismissing needs the ringing screen, so it is never done by accident from the shade.
        RingingAction.DISMISS -> null
        RingingAction.ADD_MINUTE -> TimerReceiver.intent(context, TimerReceiver.ACTION_ADD_MINUTE, id)
        RingingAction.RESTART -> TimerReceiver.intent(context, TimerReceiver.ACTION_RESTART, id)
        RingingAction.STOP -> TimerReceiver.intent(context, TimerReceiver.ACTION_REMOVE, id)
    }

    fun delivery(context: Context): Notification = background(context, R.string.sending_cues)

    fun listening(context: Context): Notification = background(context, R.string.listening_to_home_assistant)

    private fun background(context: Context, @StringRes title: Int): Notification = NotificationCompat.Builder(context, CHANNEL_DELIVERY)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(context.getString(title))
        .setPriority(NotificationCompat.PRIORITY_MIN)
        .setSilent(true)
        .build()

    /** Shows one notification per snoozed occurrence and removes the others. */
    fun syncSnoozed(context: Context, state: SchedulerState) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val snoozed = state.rings.filter { it.state == RingState.SNOOZED }
        manager.cancelOthers(CHANNEL_SNOOZED, snoozed.map { SNOOZED_BASE + it.alarmId.toInt() })
        snoozed.forEach { ring ->
            val alarm = state.alarm(ring.alarmId) ?: return@forEach
            val notification = NotificationCompat.Builder(context, CHANNEL_SNOOZED)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(alarm.label.ifBlank { context.getString(R.string.alarm) })
                .setContentText(context.getString(R.string.status_snoozed, formatTime(context, ring.at)))
                .setOngoing(true)
                .setSilent(true)
                .setContentIntent(MainActivity.show(context))
                .addAction(0, context.getString(R.string.dismiss), AlarmReceiver.intent(context, AlarmReceiver.ACTION_DISMISS, ring.alarmId))
                .build()
            manager.notify(SNOOZED_BASE + ring.alarmId.toInt(), notification)
        }
    }

    /** Asks whether the user is up once it is time to, and removes the question once it is over. */
    fun syncWakeUpCheck(context: Context, state: SchedulerState) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val check = state.wakeUpCheck?.takeIf { it.asked }
        if (check == null) {
            manager.cancel(ID_WAKE_UP_CHECK)
            return
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_WAKE_UP_CHECK)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.are_you_up))
            .setContentText(context.getString(R.string.rings_again_at, formatTime(context, check.ringsAt)))
            // Lets it through Do Not Disturb like the alarm that follows.
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setWhen(check.ringsAt)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setContentIntent(MainActivity.show(context))
            .addAction(0, context.getString(R.string.im_up), AlarmReceiver.intent(context, AlarmReceiver.ACTION_UP, check.alarmId))
            .build()
        manager.notify(ID_WAKE_UP_CHECK, notification)
    }

    /** Shows one notification per running or paused timer and removes the others. */
    fun syncTimers(context: Context, state: TimerState) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val counting = state.timers.filter { it.phase == TimerPhase.RUNNING || it.phase == TimerPhase.PAUSED }
        manager.cancelOthers(CHANNEL_TIMERS, counting.map { TIMER_BASE + it.id.toInt() })
        counting.forEach { manager.notify(TIMER_BASE + it.id.toInt(), counting(context, it)) }
    }

    private fun counting(context: Context, timer: Timer): Notification {
        fun action(name: String) = TimerReceiver.intent(context, name, timer.id)
        val builder = NotificationCompat.Builder(context, CHANNEL_TIMERS)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(timerName(context, timer))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(MainActivity.showTimers(context))
        if (timer.phase == TimerPhase.PAUSED) {
            builder
                .setShowWhen(false)
                .setContentText(context.getString(R.string.paused_at, formatRemaining(timer.pausedRemaining)))
                .addAction(0, context.getString(R.string.resume), action(TimerReceiver.ACTION_RESUME))
                .addAction(0, context.getString(R.string.stop), action(TimerReceiver.ACTION_REMOVE))
        } else {
            builder
                .setWhen(System.currentTimeMillis() + timer.remaining(SystemClock.elapsedRealtime()))
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setRequestPromotedOngoing(true)
                .addAction(0, context.getString(R.string.pause), action(TimerReceiver.ACTION_PAUSE))
                .addAction(0, context.getString(R.string.add_minute), action(TimerReceiver.ACTION_ADD_MINUTE))
        }
        return builder.build()
    }

    /** Shows the stopwatch unless it is reset. */
    fun syncStopwatch(context: Context, state: StopwatchState) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val elapsed = state.elapsed(SystemClock.elapsedRealtime())
        if (!state.running && elapsed == 0L) {
            manager.cancel(ID_STOPWATCH)
            return
        }
        fun action(name: String) = StopwatchReceiver.intent(context, name)
        val builder = NotificationCompat.Builder(context, CHANNEL_STOPWATCH)
            .setSmallIcon(R.drawable.ic_stopwatch)
            .setContentTitle(context.getString(R.string.stopwatch))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(MainActivity.showStopwatch(context))
        if (state.running) {
            builder
                .setContentText(if (state.laps.isEmpty()) null else context.getString(R.string.lap_number, state.laps.size + 1))
                .setWhen(System.currentTimeMillis() - elapsed)
                .setUsesChronometer(true)
                .setRequestPromotedOngoing(true)
                .addAction(0, context.getString(R.string.pause), action(StopwatchReceiver.ACTION_PAUSE))
                .addAction(0, context.getString(R.string.lap), action(StopwatchReceiver.ACTION_LAP))
        } else {
            builder
                .setShowWhen(false)
                .setContentText(context.getString(R.string.paused_at, formatElapsed(elapsed)))
                .addAction(0, context.getString(R.string.resume), action(StopwatchReceiver.ACTION_START))
                .addAction(0, context.getString(R.string.reset), action(StopwatchReceiver.ACTION_RESET))
        }
        manager.notify(ID_STOPWATCH, builder.build())
    }

    /** Reports a timer that stopped ringing on its own. */
    fun timerFinished(context: Context, timer: Timer) {
        val id = FINISHED_TIMER_BASE + timer.id.toInt()
        notifyProblem(context, id, context.getString(R.string.timer_finished), labelOrDuration(context, timer.asRecent), R.drawable.ic_timer, MainActivity.showTimers(context))
    }

    fun cancelTimerFinished(context: Context, timer: Timer) {
        context.getSystemService(NotificationManager::class.java).cancel(FINISHED_TIMER_BASE + timer.id.toInt())
    }

    private fun NotificationManager.cancelOthers(channel: String, shown: List<Int>) {
        activeNotifications.filter { it.notification.channelId == channel && it.id !in shown }.forEach { cancel(it.id) }
    }

    fun missed(context: Context, alarmId: Long, label: String) {
        notifyProblem(context, MISSED_BASE + alarmId.toInt(), context.getString(R.string.missed_alarm), label.ifBlank { null })
    }

    fun dropped(context: Context, job: CueJob) {
        val cue = if (job.alarmLabel.isBlank()) job.cueName else "${job.cueName} (${job.alarmLabel})"
        val text = job.failure?.let { context.getString(R.string.cue_not_delivered_reason, cue, context.getString(it.message)) }
            ?: context.getString(R.string.cue_not_delivered_text, cue)
        notifyProblem(context, job.id.hashCode(), context.getString(R.string.cue_not_delivered), text)
    }

    fun unsaved(context: Context) {
        notifyProblem(context, ID_UNSAVED, context.getString(R.string.changes_not_saved), context.getString(R.string.changes_not_saved_text))
    }

    /** One notification per [title], since each tells about other data. */
    fun unreadable(context: Context, @StringRes title: Int) {
        notifyProblem(context, title, context.getString(title), context.getString(R.string.unreadable_text))
    }

    /** Offers [release], or removes the notification when there is none to offer. */
    fun syncUpdate(context: Context, release: Release?) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (release == null) {
            manager.cancel(ID_UPDATE)
            return
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.update_available, release.version))
            .setSilent(true)
            .setContentIntent(MainActivity.show(context))
            .addAction(0, context.getString(R.string.update), MainActivity.installUpdate(context))
            .addAction(0, context.getString(R.string.skip_version), SkipReceiver.intent(context, release.version))
            .build()
        manager.notify(ID_UPDATE, notification)
    }

    private fun notifyProblem(
        context: Context,
        id: Int,
        title: String,
        text: String?,
        @DrawableRes icon: Int = R.drawable.ic_notification,
        open: PendingIntent = MainActivity.show(context),
    ) {
        val notification = NotificationCompat.Builder(context, CHANNEL_PROBLEMS)
            .setSmallIcon(icon)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle())
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(id, notification)
    }
}

/** Foreground service type for alarms, available to apps holding an exact alarm permission. */
fun Service.startForegroundExempted(id: Int, notification: Notification) {
    if (Build.VERSION.SDK_INT >= 34) {
        startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
    } else {
        startForeground(id, notification)
    }
}
