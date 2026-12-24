package com.preludealarm.android.schedule

import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.CueJob
import com.preludealarm.android.model.Occurrence
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.schedule.Planner.Companion.MINUTE
import java.time.LocalDate

/** Keeps the next occurrence of each alarm together with its cues: neither is planned nor cancelled without the other. */
class PlannedOccurrences(private val newJobId: () -> String) {
    /**
     * Makes an occurrence the only one to come of its alarm. If it already is, it stays as it is: some of its cues may have been sent,
     * and planning it again would lose the others.
     */
    fun plan(state: SchedulerState, alarm: Alarm, date: LocalDate, alarmTime: Long, now: Long): SchedulerState {
        val current = state.occurrence(alarm.id)
        if (current != null && current.date == date && current.alarmTime == alarmTime) return state
        return add(cancel(state, alarm.id, now), alarm, date, alarmTime, now)
    }

    /** Plans an occurrence of an alarm that has none, whatever cues are left of the previous ones. */
    fun add(state: SchedulerState, alarm: Alarm, date: LocalDate, alarmTime: Long, now: Long): SchedulerState {
        val occurrence = Occurrence(alarm.id, date, alarmTime, cuesEnabled = alarm.occurrenceStart(alarmTime) > now, plannedAt = now)
        val planned = state.copy(occurrences = state.occurrences + occurrence)
        return if (occurrence.cuesEnabled) addCues(planned, alarm, Anchor.ALARM_TIME, alarmTime, anchorTime = alarmTime) else planned
    }

    /** Leaves nothing to come of an alarm but the cues of the occurrence that its activation says was dismissed early. */
    fun cancel(state: SchedulerState, alarmId: Long, now: Long): SchedulerState {
        val dismissedEarly = state.activation(alarmId)?.dismissedEarly
        return state.copy(
            occurrences = state.occurrences.filterNot { it.alarmId == alarmId },
            jobs = state.jobs.filterNot { it.alarmId == alarmId && it.occurrenceAlarmTime > now && it.occurrenceAlarmTime != dismissedEarly },
        )
    }

    /** Cancels an [occurrence] with its cues, even if its alarm time is past. */
    fun cancel(state: SchedulerState, occurrence: Occurrence): SchedulerState =
        state.copy(occurrences = state.occurrences - occurrence, jobs = state.jobs.filterNot { it.isOf(occurrence) })

    /** Ends an [occurrence], whose cues still to come stay but for the [cancelledCues]. */
    fun end(state: SchedulerState, occurrence: Occurrence, cancelledCues: Set<String> = emptySet()): SchedulerState = state.copy(
        occurrences = state.occurrences - occurrence,
        jobs = state.jobs.filterNot { it.isOf(occurrence) && it.cueName in cancelledCues },
    )

    /** Adds the cues that the occurrence at [alarmTime] sends from an [anchor], which came at [anchorTime]. */
    fun addCues(state: SchedulerState, alarm: Alarm, anchor: Anchor, alarmTime: Long, anchorTime: Long): SchedulerState =
        state.copy(
            jobs = state.jobs + alarm.cues.filter { it.anchor == anchor }.map { cue ->
                val fireAt = anchorTime + cue.offsetMinutes * MINUTE
                CueJob(newJobId(), alarm.id, alarmTime, alarm.label, cue.name, fireAt, fireAt + cue.retryWindowMinutes * MINUTE)
            },
        )

    private fun CueJob.isOf(occurrence: Occurrence) = alarmId == occurrence.alarmId && occurrenceAlarmTime == occurrence.alarmTime
}

fun Alarm.occurrenceStart(alarmTime: Long): Long {
    val earliestOffset = cues.filter { it.anchor == Anchor.ALARM_TIME }.minOfOrNull { it.offsetMinutes } ?: 0
    return alarmTime + minOf(0, earliestOffset) * MINUTE
}
