package com.preludealarm.android.stopwatch

import android.content.Context
import com.preludealarm.android.clock.Moment
import com.preludealarm.android.notify.Notifications
import com.preludealarm.android.store.JsonFileStore
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Applies changes to the persisted stopwatch, then brings its notification in line with it. */
class Stopwatch(private val context: Context, private val store: JsonFileStore<StopwatchState>) {
    val state: StateFlow<StopwatchState> = store.state
    private val renderMutex = Mutex()

    suspend fun start() = change { start(it) }
    suspend fun pause() = change { pause(it) }
    suspend fun lap() = change { lap(it) }
    suspend fun reset() = change { reset() }
    suspend fun reconcile() = change { this }

    private suspend fun change(operation: StopwatchState.(Long) -> StopwatchState) {
        // Read first, so that waiting for the disk is not timed.
        val moment = Moment.now(context)
        store.update { it.catchUp(moment).operation(moment.sinceBoot) }
        renderMutex.withLock { Notifications.syncStopwatch(context, store.state.value) }
    }
}
