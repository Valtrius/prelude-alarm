package com.preludealarm.android.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.preludealarm.android.app
import kotlinx.coroutines.launch

/** Catches up after a reboot, an app update, a clock or a time zone change. */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        val app = context.app
        val pending = goAsync()
        app.scope.launch {
            try {
                app.scheduler.reconcile()
                app.timers.reconcile()
                app.stopwatch.reconcile()
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        /** Those of the manifest, checked since another app can send an intent without any. */
        val ACTIONS = setOf(
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )
    }
}
