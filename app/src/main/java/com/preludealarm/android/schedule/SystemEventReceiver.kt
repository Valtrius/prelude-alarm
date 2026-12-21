package com.preludealarm.android.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.preludealarm.android.app
import kotlinx.coroutines.launch

/** Catches up after a reboot, an app update or a clock change. */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.app
        val pending = goAsync()
        app.scope.launch {
            try {
                if (intent.action == Intent.ACTION_TIMEZONE_CHANGED) app.scheduler.zoneChanged() else app.scheduler.reconcile()
                app.timers.reconcile()
                app.stopwatch.reconcile()
            } finally {
                pending.finish()
            }
        }
    }
}
