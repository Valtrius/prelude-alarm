package com.preludealarm.android.ui.alarms

import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.Occurrence
import com.preludealarm.android.model.cuesInOrder
import com.preludealarm.android.schedule.Planner.Companion.MINUTE

sealed interface DismissedStep {
    val at: Long

    data class CueSent(val name: String, override val at: Long, val past: Boolean = false) : DismissedStep
    data class Dismissal(override val at: Long) : DismissedStep

    /** Prevented by the dismissal unless it is [past]. */
    data class EarlyRing(override val at: Long, val past: Boolean = false) : DismissedStep

    /** The ringing that the dismissal prevents. */
    data class Ringing(override val at: Long) : DismissedStep
}

/** The course of an [occurrence] dismissed at [now], before it rings. Unlike in the editor, every time is known. */
fun earlyDismissalSteps(alarm: Alarm, occurrence: Occurrence, now: Long): List<DismissedStep> {
    val (atDismissal, timed) = (if (occurrence.cuesEnabled) alarm.cuesInOrder() else emptyList()).partition { it.anchor == Anchor.DISMISSAL }
    val (past, coming) = timed.map { DismissedStep.CueSent(it.name, occurrence.alarmTime + it.offsetMinutes * MINUTE) }.partition { it.at <= now }
    val earlyRings = alarm.activeEarlyRings.map(occurrence::timeOf).filter { it > occurrence.plannedAt }.map { DismissedStep.EarlyRing(it, past = it <= now) }
    val following = atDismissal.map { DismissedStep.CueSent(it.name, now + it.offsetMinutes * MINUTE) } +
        earlyRings.filterNot { it.past } + DismissedStep.Ringing(occurrence.alarmTime) + coming
    return (earlyRings.filter { it.past } + past.map { it.copy(past = true) }).sortedBy { it.at } + DismissedStep.Dismissal(now) + following.sortedBy { it.at }
}
