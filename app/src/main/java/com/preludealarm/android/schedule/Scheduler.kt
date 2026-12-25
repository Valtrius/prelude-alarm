package com.preludealarm.android.schedule

import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.util.Log
import com.preludealarm.android.delivery.CueDeliveryService
import com.preludealarm.android.delivery.CueQueue
import com.preludealarm.android.delivery.SendFailure
import com.preludealarm.android.log.LogEntry
import com.preludealarm.android.log.plusRecent
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.CueJob
import com.preludealarm.android.model.SchedulerState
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
    private val clock: () -> Long = System::currentTimeMillis,
) : CueQueue {
    val state: StateFlow<SchedulerState> = store.state
    private val renderMutex = Mutex()

    fun planner() = Planner(ZoneId.systemDefault())

    fun now(): Long = clock()

    /** Saves an alarm, giving a new one its id, and returns the id. */
    suspend fun save(edit: AlarmEdit): Long = change { state, now ->
        val saved = if (edit.alarm.id == 0L) edit.alarm.copy(id = state.lastId + 1) else edit.alarm
        val next = save(state.copy(lastId = maxOf(state.lastId, saved.id)), edit.copy(alarm = saved), now)
        Transition(next) to saved.id
    }

    /** Makes an alarm ring as asked by another app, and returns its id. */
    suspend fun request(time: LocalTime, days: Set<Int>, label: String): Long = change { state, now ->
        val (next, id) = request(state, time, days, label, now)
        Transition(next) to id
    }

    suspend fun setEnabled(alarmIds: Collection<Long>, enabled: Boolean) =
        change { state, now -> Transition(alarmIds.fold(state) { current, id -> setEnabled(current, id, enabled, now) }) to Unit }

    suspend fun turnOff(alarmId: Long): TurnedOff? = change { state, now ->
        val (next, turnedOff) = turnOff(state, alarmId, now)
        Transition(next) to turnedOff
    }

    suspend fun skipNextInstead(turnedOff: TurnedOff) = change { state, now -> Transition(skipNextInstead(state, turnedOff, now)) to Unit }

    suspend fun cancelNext(alarmIds: List<Long>) =
        change { state, now -> Transition(cancelNext(state, alarmIds, now)) to Unit }

    suspend fun pauseAll(resumeOn: LocalDate) = change { state, now -> Transition(pauseAll(state, resumeOn, now)) to Unit }

    suspend fun resumeAll() = change { state, now -> Transition(resumeAll(state, now)) to Unit }

    suspend fun replaceAll(imported: AlarmSet, exportedAt: Long) = change { state, now -> Transition(replaceAll(state, imported, exportedAt, now)) to Unit }

    suspend fun delete(alarmIds: Collection<Long>) = change { state, _ -> Transition(alarmIds.fold(state, ::delete)) to Unit }
    suspend fun snooze(alarmId: Long) = change { state, now -> Transition(snooze(state, alarmId, now)) to Unit }
    suspend fun dismiss(alarmId: Long) = change { state, now -> Transition(dismiss(state, alarmId, now)) to Unit }
    suspend fun confirmUp() = change { state, _ -> confirmUp(state) to Unit }
    suspend fun confirmUpFromHomeAssistant(at: Long) = change { state, _ -> confirmUpFromHomeAssistant(state, at) to Unit }

    /** Kept for the log, in case the user does not answer either. */
    suspend fun reportListening(failure: SendFailure?) =
        change { state, _ -> Transition(state.copy(wakeUpCheck = state.wakeUpCheck?.copy(failure = failure))) to Unit }

    /** Dismissing an alarm before it rings also tells that the user is up. */
    suspend fun dismissEarly(alarmId: Long, cancelledCues: Set<String>) =
        change { state, now -> confirmUp(state).then { Transition(dismissEarly(it, alarmId, now, cancelledCues)) } to Unit }
    suspend fun reconcile() = change { state, _ -> Transition(state) to Unit }

    /** Publishes cues that no alarm planned. Asking again for the same ones does nothing while they wait. */
    suspend fun send(jobs: List<CueJob>) = change { state, _ -> Transition(state.copy(jobs = (state.jobs + jobs).distinctBy { it.id })) to Unit }

    override suspend fun claimDue(): ClaimedCues = change { state, now ->
        val (next, claimed) = claimDue(state, now)
        Transition(next) to claimed
    }

    override suspend fun reportDelivery(claimed: List<CueJob>, delivered: Set<String>, failure: SendFailure?): SettledCues = change { state, now ->
        val (next, settled) = reportDelivery(state, claimed, delivered, failure, now)
        Transition(next) to settled
    }

    private suspend fun render(before: SchedulerState) = renderMutex.withLock {
        val state = store.state.value
        SystemAlarms.sync(context, before.wakeUps, state.wakeUps)
        Notifications.syncSnoozed(context, state)
        Notifications.syncWakeUpCheck(context, state)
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
        val (before, transition, result) = store.updateAndGet { state ->
            val caughtUp = planner.reconcile(state, now)
            val (operated, result) = planner.operation(caughtUp.state, now)
            val transition = caughtUp.then { operated }
            transition.state to Triple(state, transition, result)
        }
        transition.missed.forEach { Notifications.missed(context, it.alarmId, it.label) }
        if (transition.checked.isNotEmpty()) {
            val entries = transition.checked.map { LogEntry(now, it.label, it.outcome, it.failure) }
            log.update { it.plusRecent(entries) }
        }
        render(before)
        result
    }
}
