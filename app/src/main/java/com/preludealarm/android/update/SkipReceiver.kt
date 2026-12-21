package com.preludealarm.android.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.preludealarm.android.app
import com.preludealarm.android.notify.Notifications
import kotlinx.coroutines.launch

/** Stops offering the version of an update notification. */
class SkipReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val version = intent.getStringExtra(EXTRA_VERSION) ?: return
        val updater = context.app.updater
        val pending = goAsync()
        context.app.scope.launch {
            try {
                updater.skip(version)
                Notifications.syncUpdate(context, updater.check.value.offered)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val EXTRA_VERSION = "version"

        fun intent(context: Context, version: String): PendingIntent = PendingIntent.getBroadcast(
            context, 0, Intent(context, SkipReceiver::class.java).putExtra(EXTRA_VERSION, version),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
