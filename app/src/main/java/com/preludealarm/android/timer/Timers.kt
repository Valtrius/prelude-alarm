package com.preludealarm.android.timer

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.Context
import com.preludealarm.android.clock.Moment
import com.preludealarm.android.model.CueJob
import com.preludealarm.android.notify.Notifications
import com.preludealarm.android.ringing.RingingService
import com.preludealarm.android.store.JsonFileStore
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Applies changes to the persisted timers, then brings AlarmManager, notifications and ringing in line with them. */
class Timers(
    private val context: Context,
    private val store: JsonFileStore<TimerState>,
    private val sendCues: suspend (List<CueJob>) -> Unit,
) {
    val state: StateFlow<TimerState> = store.state
    private val renderMutex = Mutex()
    private val cueMutex = Mutex()

    suspend fun start(timer: RecentTimer) = change { start(timer, it) }
    suspend fun startPinned(id: String, orElse: RecentTimer) = change { startPinned(id, orElse, it) }
    suspend fun pause(id: Long) = change { pause(id, it) }
    suspend fun resume(id: Long) = change { resume(id, it) }
    suspend fun reset(id: Long) = change { reset(id) }
    suspend fun restart(id: Long) = change { restart(id, it) }
    suspend fun addMinute(id: Long) = change { addMinute(id, it) }
    suspend fun rename(id: Long, label: String) = change { rename(id, label) }
    suspend fun remove(id: Long) = change { remove(id) }
    suspend fun restore(timer: Timer) = change { restore(timer) }
    suspend fun pin(recent: RecentTimer) = change { pin(recent) }
    suspend fun unpin(id: String) = change { unpin(id) }
    suspend fun editPinned(id: String, new: RecentTimer) = change { editPinned(id, new) }
    suspend fun arrangePinned(order: List<String>) = change { arrangePinned(order) }
    suspend fun replacePinned(pinned: List<PinnedTimer>) = change { replacePinned(pinned) }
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
        sendDueCues()
    }

    /** Only forgets the cues once they are saved elsewhere: if the app is killed in between, one is sent twice rather than never. */
    private suspend fun sendDueCues() = cueMutex.withLock {
        val due = store.state.value.dueCues
        if (due.isEmpty()) return@withLock
        sendCues(due)
        store.update { it.copy(dueCues = it.dueCues - due.toSet()) }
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
