package com.preludealarm.android.timer

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.Context
import com.preludealarm.android.clock.Moment
import com.preludealarm.android.notify.Notifications
import com.preludealarm.android.ringing.RingingService
import com.preludealarm.android.store.JsonFileStore
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Applies changes to the persisted timers, then brings AlarmManager, notifications and ringing in line with them. */
class Timers(private val context: Context, private val store: JsonFileStore<TimerState>) {
    val state: StateFlow<TimerState> = store.state
    private val renderMutex = Mutex()

    suspend fun start(duration: Long, label: String) = change { start(duration, label, it) }
    suspend fun pause(id: Long) = change { pause(id, it) }
    suspend fun resume(id: Long) = change { resume(id, it) }
    suspend fun reset(id: Long) = change { reset(id) }
    suspend fun restart(id: Long) = change { restart(id, it) }
    suspend fun addMinute(id: Long) = change { addMinute(id, it) }
    suspend fun rename(id: Long, label: String) = change { rename(id, label) }
    suspend fun remove(id: Long) = change { remove(id) }
    suspend fun restore(timer: Timer) = change { restore(timer) }
    suspend fun pin(recent: RecentTimer) = change { pin(recent) }
    suspend fun unpin(recent: RecentTimer) = change { unpin(recent) }
    suspend fun editPinned(old: RecentTimer, new: RecentTimer) = change { editPinned(old, new) }
    suspend fun arrangePinned(order: List<RecentTimer>) = change { arrangePinned(order) }
    suspend fun replacePinned(pinned: List<RecentTimer>) = change { replacePinned(pinned) }
    suspend fun forget(recent: RecentTimer) = change { forget(recent) }
    suspend fun reconcile() = change { this }

    /** Runs to the end even if its caller is cancelled, such as the ringing screen closing on stop. */
    private suspend fun change(operation: TimerState.(Long) -> TimerState) = withContext(NonCancellable) {
        val (before, after) = store.updateAndGet { state ->
            val moment = Moment.now(context)
            val next = state.catchUp(moment).operation(moment.sinceBoot)
            next to (state.finished to next.finished)
        }
        after.filterNot { it.id in before.map(Timer::id) }.forEach { Notifications.timerFinished(context, it) }
        before.filterNot { it.id in after.map(Timer::id) }.forEach { Notifications.cancelTimerFinished(context, it) }
        render()
    }

    // USE_EXACT_ALARM is granted at install and cannot be revoked.
    @SuppressLint("MissingPermission")
    private suspend fun render() = renderMutex.withLock {
        val state = store.state.value
        val manager = context.getSystemService(AlarmManager::class.java)
        val changed = TimerReceiver.intent(context, TimerReceiver.ACTION_RECONCILE, 0)
        when (val next = state.nextChange) {
            null -> manager.cancel(changed)
            else -> manager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, next, changed)
        }
        Notifications.syncTimers(context, state)
        if (state.ringing != null) RingingService.start(context)
    }
}
