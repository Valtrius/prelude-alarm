package com.preludealarm.android.schedule

import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Occurrence
import com.preludealarm.android.model.RingState
import com.preludealarm.android.model.SchedulerState
import java.time.LocalDate
import java.time.LocalTime

/** What there is to tell about the alarms at a given moment, in the order of their times. */
data class Overview(val alarms: List<Condition>, val pause: PauseOfAll?, val canPauseAll: Boolean)

/** The pause of every alarm, and the [first] occurrence after it. */
data class PauseOfAll(val resumeOn: LocalDate, val first: Occurrence?)

/** Where an alarm stands, at the [time] of its current or next occurrence, and what the user can do about it. */
data class Condition(val alarm: Alarm, val time: LocalTime, val mode: Mode, val status: Status?, val action: Action?) {
    enum class Mode { OFF, PAUSED, ON }

    enum class Action { DISMISS, CONFIRM_UP, DISMISS_EARLY }

    sealed interface Status {
        data object Ringing : Status
        data class Snoozed(val until: Long) : Status
        data class RingsAgain(val at: Long) : Status
        data class ChecksWakeUp(val at: Long) : Status
        data class Resumes(val on: LocalDate) : Status

        /** The next occurrence was planned too late to send its cues. */
        data object NoCues : Status

        /** The next occurrence is on another day. */
        data class Rings(val on: LocalDate) : Status

        /** The next occurrence is not at the [usual] time of the alarm. */
        data class RingsAtOtherTime(val on: LocalDate, val usual: LocalTime) : Status
    }
}

fun Planner.overview(state: SchedulerState, now: Long): Overview {
    val alarms = state.alarms.map { condition(state, it, now) }.sortedBy { it.time }
    val pause = state.pausedUntil(localDate(now))?.let { resumeOn ->
        val paused = state.activations.filter { it.resumeOn == resumeOn }
        PauseOfAll(resumeOn, paused.mapNotNull { state.occurrence(it.alarmId) }.minByOrNull { it.alarmTime })
    }
    return Overview(alarms, pause, canPauseAll = pause == null && alarms.any { it.mode != Condition.Mode.OFF && it.alarm.repeats })
}

fun Planner.condition(state: SchedulerState, alarm: Alarm, now: Long): Condition {
    val today = localDate(now)
    val time = occurrenceTime(state, alarm)
    val activation = state.activation(alarm.id)
    val occurrence = state.occurrence(alarm.id)
    val ring = state.ring(alarm.id)
    val check = state.wakeUpCheck?.takeIf { it.alarmId == alarm.id }
    val mode = when {
        activation == null -> Condition.Mode.OFF
        activation.isPaused(today) -> Condition.Mode.PAUSED
        else -> Condition.Mode.ON
    }
    val status = when {
        ring?.state == RingState.RINGING -> Condition.Status.Ringing
        ring?.state == RingState.SNOOZED -> Condition.Status.Snoozed(ring.at)
        check?.asked == true -> Condition.Status.RingsAgain(check.ringsAt)
        check != null -> Condition.Status.ChecksWakeUp(check.askAt)
        occurrence == null -> null
        mode == Condition.Mode.PAUSED -> Condition.Status.Resumes(occurrence.date)
        !occurrence.cuesEnabled && alarm.cues.isNotEmpty() -> Condition.Status.NoCues
        time != alarm.time -> Condition.Status.RingsAtOtherTime(occurrence.date, alarm.time)
        occurrence.date != today -> Condition.Status.Rings(occurrence.date)
        else -> null
    }
    val canDismissEarly = canDismissEarly(state, alarm.id, now)
    val action = when {
        // Being up ends a snoozed early ring along with what it announces.
        ring?.state == RingState.SNOOZED && !(ring.isEarly && canDismissEarly) -> Condition.Action.DISMISS
        check != null -> Condition.Action.CONFIRM_UP
        canDismissEarly -> Condition.Action.DISMISS_EARLY
        else -> null
    }
    return Condition(alarm, time, mode, status, action)
}
