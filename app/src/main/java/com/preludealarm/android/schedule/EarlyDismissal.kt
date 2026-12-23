package com.preludealarm.android.schedule

import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.schedule.Planner.Companion.MINUTE
import java.time.LocalDate

/** The course of an occurrence if it is dismissed before its [alarmTime], and the date of the [next] one. */
data class EarlyDismissal(val alarmTime: Long, val next: LocalDate?, val steps: List<DismissedStep>)

sealed interface DismissedStep {
    val at: Long

    data class CueSent(val name: String, override val at: Long, val past: Boolean = false) : DismissedStep
    data class Dismissal(override val at: Long) : DismissedStep

    /** Prevented by the dismissal unless it is [past]. */
    data class EarlyRing(override val at: Long, val past: Boolean = false) : DismissedStep

    /** The ringing that the dismissal prevents. */
    data class Ringing(override val at: Long) : DismissedStep
}

/** What dismissing the next occurrence of an alarm would do, or null when it is too soon or too late for it. */
fun Planner.earlyDismissal(state: SchedulerState, alarmId: Long, now: Long): EarlyDismissal? {
    if (!canDismissEarly(state, alarmId, now)) return null
    val alarm = state.alarm(alarmId) ?: return null
    val occurrence = state.occurrence(alarmId) ?: return null
    val dismissed = dismissEarly(state, alarmId, now)

    val planned = state.jobs.mapTo(mutableSetOf()) { it.id }
    val following = dismissed.jobs
        .filter { it.alarmId == alarmId && it.occurrenceAlarmTime == occurrence.alarmTime && (it.fireAt > now || it.id !in planned) }
        .map { DismissedStep.CueSent(it.cueName, it.fireAt) }
    val past = if (occurrence.cuesEnabled) {
        alarm.cues.filter { it.anchor == Anchor.ALARM_TIME }
            .map { DismissedStep.CueSent(it.name, occurrence.alarmTime + it.offsetMinutes * MINUTE, past = true) }
            .filter { it.at <= now }
    } else {
        emptyList()
    }
    val (pastRings, prevented) = alarm.activeEarlyRings.map(occurrence::timeOf).filter { it > occurrence.plannedAt }
        .map { DismissedStep.EarlyRing(it, past = it <= now) }
        .partition { it.past }

    val steps = (pastRings + past).sortedBy { it.at } + DismissedStep.Dismissal(now) +
        (following + prevented + DismissedStep.Ringing(occurrence.alarmTime)).sortedBy { it.at }
    return EarlyDismissal(occurrence.alarmTime, dismissed.occurrence(alarmId)?.date, steps)
}
