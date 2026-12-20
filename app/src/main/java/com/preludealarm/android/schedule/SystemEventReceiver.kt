package com.preludealarm.android.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.preludealarm.android.app
import kotlinx.coroutines.launch

/** Catches up after a reboot, an app update or a clock change. */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val scheduler = context.app.scheduler
        val pending = goAsync()
        context.app.scope.launch {
            try {
                if (intent.action == Intent.ACTION_TIMEZONE_CHANGED) scheduler.zoneChanged() else scheduler.reconcile()
            } finally {
                pending.finish()
            }
        }
    }
}
