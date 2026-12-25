package com.preludealarm.android.timer

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.UserManager
import android.provider.AlarmClock
import com.preludealarm.android.R
import com.preludealarm.android.ui.ClockRequestActivity
import com.preludealarm.android.ui.labelAndDuration
import com.preludealarm.android.ui.labelOrDuration

/** Offers the [pinned] timers on a long press of the app's icon. */
fun syncTimerShortcuts(context: Context, pinned: List<RecentTimer>) {
    // Shortcuts are out of reach before the first unlock, but survive a reboot.
    if (!context.getSystemService(UserManager::class.java).isUserUnlocked) return
    val manager = context.getSystemService(ShortcutManager::class.java)
    // Two may only differ by their cue, which a shortcut does not show.
    val distinct = pinned.distinctBy { it.duration to it.label }
    manager.dynamicShortcuts = distinct.take(manager.maxShortcutCountPerActivity).mapIndexed { rank, timer ->
        ShortcutInfo.Builder(context, "timer ${timer.duration} ${timer.label}")
            .setShortLabel(labelOrDuration(context, timer))
            .setLongLabel(labelAndDuration(context, timer))
            .setIcon(Icon.createWithResource(context, R.mipmap.ic_shortcut_timer))
            .setRank(rank)
            .setIntent(
                Intent(context, ClockRequestActivity::class.java)
                    .setAction(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, (timer.duration / 1000).toInt())
                    .putExtra(AlarmClock.EXTRA_MESSAGE, timer.label)
                    .putExtra(ClockRequestActivity.EXTRA_PINNED, true),
            )
            .build()
    }
}
