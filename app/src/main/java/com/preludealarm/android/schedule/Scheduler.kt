package com.preludealarm.android.schedule

import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.util.Log
import com.preludealarm.android.delivery.CueDeliveryService
import com.preludealarm.android.delivery.SendFailure
import com.preludealarm.android.log.LogEntry
import com.preludealarm.android.log.Outcome
import com.preludealarm.android.log.plusRecent
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.CueJob
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.mqtt.cueTopic
import com.preludealarm.android.notify.Notifications
import com.preludealarm.android.ringing.RingingService
import com.preludealarm.android.store.JsonFileStore
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Applies the planner's rules to the persisted state, then brings the system in line with it:
 * AlarmManager alarms, notifications and the ringing service.
 */
class Scheduler(
    private val context: Context,
    private val store: JsonFileStore<SchedulerState>,
    private val log: JsonFileStore<List<LogEntry>>,
    private val device: () -> String,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val state: StateFlow<SchedulerState> = store.state
    private val renderMutex = Mutex()

    fun planner() = Planner(ZoneId.systemDefault())

    fun now(): Long = clock()

    /** Saves an alarm, giving a new one its id, and returns the id. */
    suspend fun save(alarm: Alarm): Long = change { state, now ->
        val saved = if (alarm.id == 0L) alarm.copy(id = state.lastId + 1) else alarm
        val next = save(state.copy(lastId = maxOf(state.lastId, saved.id)), saved, now)
        Transition(next) to saved.id
    }

    /** Makes an alarm ring as asked by another app, and returns its id. */
    suspend fun request(time: LocalTime, days: Set<Int>, label: String): Long = change { state, now ->
        val (next, id) = request(state, time, days, label, now)
        Transition(next) to id
    }

    suspend fun setEnabled(alarmIds: Collection<Long>, enabled: Boolean) =
        change { state, now -> Transition(alarmIds.fold(state) { current, id -> setEnabled(current, id, enabled, now) }) to Unit }

    suspend fun pause(alarmId: Long, resumeOn: LocalDate) = change { state, now -> Transition(pause(state, alarmId, resumeOn, now)) to Unit }

    suspend fun cancelNext(alarmIds: List<Long>) =
        change { state, now -> Transition(cancelNext(state, alarmIds, now)) to Unit }

    suspend fun pauseAll(resumeOn: LocalDate) = change { state, now -> Transition(pauseAll(state, resumeOn, now)) to Unit }

    suspend fun resumeAll() = change { state, now -> Transition(resumeAll(state, now)) to Unit }

    suspend fun replaceAll(imported: List<Alarm>, exportedAt: Long) = change { state, now -> Transition(replaceAll(state, imported, exportedAt, now)) to Unit }

    suspend fun delete(alarmIds: Collection<Long>) = change { state, _ -> Transition(alarmIds.fold(state, ::delete)) to Unit }
    suspend fun snooze(alarmId: Long) = change { state, now -> Transition(snooze(state, alarmId, now)) to Unit }
    suspend fun dismiss(alarmId: Long) = change { state, now -> Transition(dismiss(state, alarmId, now)) to Unit }
    suspend fun dismissEarly(alarmId: Long, cancelledCues: Set<String>) =
        change { state, now -> Transition(dismissEarly(state, alarmId, now, cancelledCues)) to Unit }
    suspend fun ringTimedOut(alarmId: Long, ringingSince: Long) = change { state, now -> ringTimedOut(state, alarmId, ringingSince, now) to Unit }
    suspend fun reconcile() = change { state, _ -> Transition(state) to Unit }

    suspend fun claimDue(): List<CueJob> = change { state, now -> claimDue(state, now) }

    suspend fun reportDelivery(claimed: List<CueJob>, delivered: Set<String>, failure: SendFailure?) =
        change { state, now -> reportDelivery(state, claimed, delivered, failure, now) to Unit }

    suspend fun logTest(topic: String) {
        log.update { it.plusRecent(listOf(LogEntry(clock(), topic, Outcome.TEST))) }
    }

    private suspend fun render(before: SchedulerState) = renderMutex.withLock {
        val state = store.state.value
        SystemAlarms.sync(context, before.wakeUps, state.wakeUps)
        Notifications.syncSnoozed(context, state)
        if (state.ringing != null) RingingService.start(context)
        if (state.jobs.any { it.nextAttemptAt <= clock() }) deliverNow()
    }

    /** AlarmManager puts off by 5 seconds an alarm set for now. It still makes up for a start refused in the background. */
    private fun deliverNow() {
        try {
            CueDeliveryService.start(context)
        } catch (e: ForegroundServiceStartNotAllowedException) {
            Log.w("Scheduler", "Due cues left to the next alarm", e)
        }
    }

    /**
     * Every change first catches up with whatever came due, so it never acts on a stale occurrence.
     * It runs to the end even if its caller is cancelled, such as the ringing screen closing on dismiss.
     */
    private suspend fun <R> change(operation: Planner.(SchedulerState, Long) -> Pair<Transition, R>): R = withContext(NonCancellable) {
        val now = clock()
        val planner = planner()
        val (before, events, result) = store.updateAndGet { state ->
            val caughtUp = planner.reconcile(state, now)
            val (transition, result) = planner.operation(caughtUp.state, now)
            transition.state to Triple(state, caughtUp.events + transition.events, result)
        }
        handle(events)
        render(before)
        result
    }

    private suspend fun handle(events: List<SchedulerEvent>) {
        val device = device()
        val entries = events.mapNotNull { event ->
            when (event) {
                is SchedulerEvent.Published -> LogEntry(event.at, cueTopic(device, event.job.cueName), Outcome.PUBLISHED)
                is SchedulerEvent.Dropped -> LogEntry(event.at, cueTopic(device, event.job.cueName), Outcome.DROPPED, event.job.failure)
                is SchedulerEvent.Missed -> null
            }
        }
        if (entries.isNotEmpty()) log.update { it.plusRecent(entries) }
        events.forEach { event ->
            when (event) {
                is SchedulerEvent.Dropped -> Notifications.dropped(context, event.job)
                is SchedulerEvent.Missed -> Notifications.missed(context, event.alarmId, event.label)
                is SchedulerEvent.Published -> Unit
            }
        }
    }
}
