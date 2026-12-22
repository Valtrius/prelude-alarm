package com.preludealarm.android.delivery

import com.preludealarm.android.PreludeApp
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.mqtt.Announcement
import com.preludealarm.android.mqtt.discoveryMessages
import com.preludealarm.android.store.JsonFileStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Keeps Home Assistant's list of this phone's cues up to date. */
class CueAnnouncer(private val app: PreludeApp, private val announced: JsonFileStore<Announcement?>) {
    private val mutex = Mutex()

    /**
     * Announces the cues if they changed since the last time it succeeded, or if [again] in case the broker lost them.
     * A failure is made up for the next time this is called.
     */
    suspend fun sync(again: Boolean = false) = mutex.withLock {
        val settings = app.settings.state.value.takeIf { it.isConnectionConfigured } ?: return@withLock
        val wanted = Announcement(settings.broker.host, settings.broker.port, settings.device, app.scheduler.state.value.cueNames)
        val last = announced.state.value
        if (wanted == last && !again) return@withLock
        val messages = discoveryMessages(last, wanted)
        if (messages.isEmpty() || app.cueSender.send(settings, messages).error == null) announced.update { wanted }
    }
}

/** Cues of the same name share one topic, whatever the alarm. */
val SchedulerState.cueNames: Set<String> get() = alarms.flatMapTo(mutableSetOf()) { alarm -> alarm.cues.map { it.name } }
