package com.preludealarm.android.clock

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/** Time since boot ignores clock changes but restarts from zero on every [boot]; [wall] links one boot to the next. */
data class Moment(val sinceBoot: Long, val wall: Long, val boot: Int) {
    companion object {
        fun now(context: Context) = Moment(
            sinceBoot = SystemClock.elapsedRealtime(),
            wall = System.currentTimeMillis(),
            boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0),
        )
    }
}
