package com.preludealarm.android.stopwatch

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.preludealarm.android.app
import kotlinx.coroutines.launch

class StopwatchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val stopwatch = context.app.stopwatch
        val pending = goAsync()
        context.app.scope.launch {
            try {
                when (intent.action) {
                    ACTION_START -> stopwatch.start()
                    ACTION_PAUSE -> stopwatch.pause()
                    ACTION_LAP -> stopwatch.lap()
                    ACTION_RESET -> stopwatch.reset()
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_START = "com.preludealarm.android.STOPWATCH_START"
        const val ACTION_PAUSE = "com.preludealarm.android.STOPWATCH_PAUSE"
        const val ACTION_LAP = "com.preludealarm.android.STOPWATCH_LAP"
        const val ACTION_RESET = "com.preludealarm.android.STOPWATCH_RESET"

        fun intent(context: Context, action: String): PendingIntent =
            PendingIntent.getBroadcast(context, 0, Intent(context, StopwatchReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
    }
}
