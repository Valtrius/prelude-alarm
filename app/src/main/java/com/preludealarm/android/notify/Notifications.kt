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
import androidx.core.app.NotificationCompat
import com.preludealarm.android.R
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.CueJob
import com.preludealarm.android.model.Ring
import com.preludealarm.android.model.RingState
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.ringing.RingingActivity
import com.preludealarm.android.schedule.AlarmReceiver
import com.preludealarm.android.ui.MainActivity
import com.preludealarm.android.ui.formatTime
import com.preludealarm.android.update.Release
import com.preludealarm.android.update.SkipReceiver

object Notifications {
    private const val CHANNEL_RINGING = "ringing"
    private const val CHANNEL_SNOOZED = "snoozed"
    private const val CHANNEL_DELIVERY = "delivery"
    private const val CHANNEL_PROBLEMS = "problems"
    private const val CHANNEL_UPDATES = "updates"

    const val ID_RINGING = 1
    const val ID_DELIVERY = 2
    private const val ID_UPDATE = 3
    private const val SNOOZED_BASE = 10_000
    private const val MISSED_BASE = 20_000

    fun createChannels(context: Context) {
        val channels = listOf(
            NotificationChannel(CHANNEL_RINGING, context.getString(R.string.channel_ringing), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
            },
            NotificationChannel(CHANNEL_SNOOZED, context.getString(R.string.channel_snoozed), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CHANNEL_DELIVERY, context.getString(R.string.channel_delivery), NotificationManager.IMPORTANCE_MIN),
            NotificationChannel(CHANNEL_PROBLEMS, context.getString(R.string.channel_problems), NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CHANNEL_UPDATES, context.getString(R.string.updates), NotificationManager.IMPORTANCE_LOW),
        )
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(channels)
    }

    fun ringing(context: Context, alarm: Alarm?, ring: Ring?): Notification {
        val fullScreen = PendingIntent.getActivity(
            context, 0, Intent(context, RingingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CHANNEL_RINGING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(alarm?.let { formatTime(context, it.hour, it.minute) } ?: context.getString(R.string.alarm))
            .setContentText(alarm?.label?.ifBlank { null })
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(fullScreen)
            .setFullScreenIntent(fullScreen, true)
            .apply {
                // Dismissing needs the ringing screen, so it is never done by accident from the shade.
                if (ring != null) addAction(0, context.getString(R.string.snooze), AlarmReceiver.intent(context, AlarmReceiver.ACTION_SNOOZE, ring.alarmId))
            }
            .build()
    }

    fun delivery(context: Context): Notification = NotificationCompat.Builder(context, CHANNEL_DELIVERY)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(context.getString(R.string.sending_cues))
        .setPriority(NotificationCompat.PRIORITY_MIN)
        .setSilent(true)
        .build()

    /** Shows one notification per snoozed occurrence and removes the others. */
    fun syncSnoozed(context: Context, state: SchedulerState) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val snoozed = state.rings.filter { it.state == RingState.SNOOZED }
        val shown = snoozed.mapTo(mutableSetOf()) { SNOOZED_BASE + it.alarmId.toInt() }
        manager.activeNotifications
            .filter { it.notification.channelId == CHANNEL_SNOOZED && it.id !in shown }
            .forEach { manager.cancel(it.id) }
        snoozed.forEach { ring ->
            val alarm = state.alarm(ring.alarmId) ?: return@forEach
            val notification = NotificationCompat.Builder(context, CHANNEL_SNOOZED)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(alarm.label.ifBlank { context.getString(R.string.alarm) })
                .setContentText(context.getString(R.string.status_snoozed, formatTime(context, ring.at)))
                .setOngoing(true)
                .setSilent(true)
                .setContentIntent(openApp(context))
                .addAction(0, context.getString(R.string.dismiss), AlarmReceiver.intent(context, AlarmReceiver.ACTION_DISMISS, ring.alarmId))
                .build()
            manager.notify(SNOOZED_BASE + ring.alarmId.toInt(), notification)
        }
    }

    fun missed(context: Context, alarmId: Long, label: String) {
        notifyProblem(context, MISSED_BASE + alarmId.toInt(), context.getString(R.string.missed_alarm), label.ifBlank { null })
    }

    fun dropped(context: Context, job: CueJob) {
        val text = if (job.alarmLabel.isBlank()) {
            context.getString(R.string.cue_not_delivered_text_unlabeled, job.cueName)
        } else {
            context.getString(R.string.cue_not_delivered_text, job.cueName, job.alarmLabel)
        }
        notifyProblem(context, job.id.hashCode(), context.getString(R.string.cue_not_delivered), text)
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
            .setContentIntent(openApp(context))
            .addAction(0, context.getString(R.string.update), MainActivity.installUpdate(context))
            .addAction(0, context.getString(R.string.skip_version), SkipReceiver.intent(context, release.version))
            .build()
        manager.notify(ID_UPDATE, notification)
    }

    private fun notifyProblem(context: Context, id: Int, title: String, text: String?) {
        val notification = NotificationCompat.Builder(context, CHANNEL_PROBLEMS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(id, notification)
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )
}

/** Foreground service type for alarms, available to apps holding an exact alarm permission. */
fun Service.startForegroundExempted(id: Int, notification: Notification) {
    if (Build.VERSION.SDK_INT >= 34) {
        startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
    } else {
        startForeground(id, notification)
    }
}
