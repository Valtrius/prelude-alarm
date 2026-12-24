package com.preludealarm.android.schedule

import com.preludealarm.android.delivery.SendFailure
import com.preludealarm.android.log.Outcome
import com.preludealarm.android.model.Activation
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.ChangedTime
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.CueJob
import com.preludealarm.android.model.EarlyRing
import com.preludealarm.android.model.Occurrence
import com.preludealarm.android.model.Pause
import com.preludealarm.android.model.Ring
import com.preludealarm.android.model.RingState
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.model.WakeUpCheck
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/** An occurrence of an alarm that ended without being dismissed. */
data class Missed(val alarmId: Long, val label: String)

/** How the wake-up check of an alarm ended. */
data class CheckedWakeUp(val label: String, val outcome: Outcome, val failure: SendFailure? = null)

/** The cues to publish now, and those whose retry window ended before. */
data class ClaimedCues(val due: List<CueJob>, val expired: List<CueJob>)

data class SettledCues(val published: List<CueJob>, val dropped: List<CueJob>)

data class Transition(val state: SchedulerState, val missed: List<Missed> = emptyList(), val checked: List<CheckedWakeUp> = emptyList()) {
    fun then(next: (SchedulerState) -> Transition): Transition {
        val result = next(state)
        return Transition(result.state, missed + result.missed, checked + result.checked)
    }
}

/** The alarms of an export, with those that are on and the pause of all of them. */
class AlarmSet(val alarms: List<Alarm>, val activations: List<Activation>, val resumeOn: LocalDate?)

/** What turning an alarm off took away, so that it can become skipping its next occurrence only. */
data class TurnedOff(val activation: Activation, val occurrence: Occurrence, val jobs: List<CueJob>, val wakeUpCheck: WakeUpCheck?)

sealed interface AlarmSearch {
    data object Any : AlarmSearch
    data object Next : AlarmSearch
    data class At(val time: LocalTime) : AlarmSearch
    data class Labelled(val label: String) : AlarmSearch
}

/** Pure scheduling rules: every function returns the new state for a given moment and time zone. */
class Planner(
    private val zone: ZoneId,
    private val newJobId: () -> String = { UUID.randomUUID().toString() },
) {
    private fun alarmTimeOn(alarm: Alarm, activation: Activation, date: LocalDate): Long =
        date.atTime(activation.changedTimeOn(date) ?: alarm.time).atZone(zone).toInstant().toEpochMilli()

    fun localDate(epochMillis: Long): LocalDate = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()

    fun occurrenceStart(alarm: Alarm, alarmTime: Long): Long {
        val earliestOffset = alarm.cues.filter { it.anchor == Anchor.ALARM_TIME }.minOfOrNull { it.offsetMinutes } ?: 0
        return alarmTime + minOf(0, earliestOffset) * MINUTE
    }

    /** The first occurrence date whose alarm time is after [after] and that is dated after [afterDate]. */
    private fun nextDate(alarm: Alarm, activation: Activation, after: Long, afterDate: LocalDate? = null): LocalDate? {
        var start = localDate(after)
        if (afterDate != null && afterDate >= start) start = afterDate.plusDays(1)
        if (activation.resumeOn != null && activation.resumeOn > start) start = activation.resumeOn
        if (!alarm.repeats && alarm.date != null && alarm.date > start) start = alarm.date
        return (0L..7L).map { start.plusDays(it) }
            .firstOrNull { date -> alarm.ringsOn(date.dayOfWeek) && alarmTimeOn(alarm, activation, date).let { it > after && it != activation.dismissedEarly } }
    }

    /** The occurrence the alarm would get if it were saved now. */
    fun preview(state: SchedulerState, alarm: Alarm, now: Long, pause: Pause? = null, changedTimes: List<ChangedTime>? = null): Occurrence? =
        save(state, alarm, now, pause, changedTimes).occurrence(alarm.id)

    /** The time of day of the current occurrence of an alarm, or else of its next one. */
    fun occurrenceTime(state: SchedulerState, alarm: Alarm): LocalTime {
        val alarmTime = state.ring(alarm.id)?.alarmTime
            ?: state.wakeUpCheck?.takeIf { it.alarmId == alarm.id }?.alarmTime
            ?: state.occurrence(alarm.id)?.alarmTime
        return alarmTime?.let { state.activation(alarm.id)?.changedTimeOn(localDate(it)) } ?: alarm.time
    }

    /**
     * Saves the settings of an alarm and turns it on. What became of its occurrences stays, unless [pause] or [changedTimes] tell otherwise.
     * Only the next occurrence can have another time: one changed for a later occurrence, which was the next one until then, is forgotten.
     */
    fun save(state: SchedulerState, alarm: Alarm, now: Long, pause: Pause? = null, changedTimes: List<ChangedTime>? = null): SchedulerState {
        val exists = state.alarm(alarm.id) != null
        val alarms = if (exists) state.alarms.map { if (it.id == alarm.id) alarm else it } else state.alarms + alarm
        val rings = if (alarm.silent) state.rings.filterNot { it.alarmId == alarm.id } else state.rings
        val activation = state.activation(alarm.id) ?: Activation(alarm.id)
        val resumeOn = if (pause != null) pause.resumeOn else activation.resumeOn
        val chosen = if (alarm.repeats) {
            activation.copy(resumeOn = resumeOn, changedTimes = changedTimes ?: activation.changedTimes)
        } else {
            activation.copy(resumeOn = null, changedTimes = emptyList())
        }
        val next = nextDate(alarm, chosen, now)
        val saved = state.copy(alarms = alarms, rings = rings)
            .with(chosen.copy(changedTimes = chosen.changedTimes.filter { next == null || it.date <= next }))
        return replan(if (alarm.silent) saved.withoutCheckOf(alarm.id) else saved, alarm.id, now)
    }

    /**
     * Makes an alarm ring at the next [time] of [days], and returns its id. An alarm that already does, or did before
     * it was turned off or paused, is used with its cues rather than doubled, unless another [label] is asked for.
     */
    fun request(state: SchedulerState, time: LocalTime, days: Set<Int>, label: String, now: Long): Pair<SchedulerState, Long> {
        val requested = Alarm(state.lastId + 1, time.hour, time.minute, label, days)
        val next = preview(state, requested, now)
        val candidates = state.alarms.filter { !it.silent && (label.isBlank() || it.label.equals(label, ignoreCase = true)) }
        val same = candidates.filter { it.time == time && it.days == days }
        val planned = (if (days.isEmpty()) candidates else same).firstOrNull { state.occurrence(it.id)?.alarmTime == next?.alarmTime }
        if (planned != null) return state to planned.id
        // One that rings once may be for a later day.
        val existing = same.firstOrNull { nextDate(it, Activation(it.id), now) == next?.date } ?: return save(state.copy(lastId = requested.id), requested, now) to requested.id
        return setEnabled(state, existing.id, enabled = true, now) to existing.id
    }

    /** Turning an alarm on also brings back the occurrences skipped or dismissed early, at their usual time. */
    fun setEnabled(state: SchedulerState, alarmId: Long, enabled: Boolean, now: Long): SchedulerState {
        if (state.alarm(alarmId) == null) return state
        val updated = if (enabled) {
            state.with(Activation(alarmId))
        } else {
            state.copy(rings = state.rings.filterNot { it.alarmId == alarmId }).withoutActivationOf(alarmId).withoutCheckOf(alarmId)
        }
        return replan(updated, alarmId, now)
    }

    /** Turns an alarm off. Also returns what [skipNextInstead] needs, unless it rings once, or rings now: there would be no telling which one is next. */
    fun turnOff(state: SchedulerState, alarmId: Long, now: Long): Pair<SchedulerState, TurnedOff?> {
        val off = setEnabled(state, alarmId, enabled = false, now)
        val activation = state.activation(alarmId)
        val occurrence = state.occurrence(alarmId)
        val offered = state.alarm(alarmId)?.repeats == true && state.ring(alarmId)?.isEarly != false
        if (!offered || activation == null || occurrence == null) return off to null
        return off to TurnedOff(activation, occurrence, jobs = state.jobs - off.jobs.toSet(), wakeUpCheck = state.wakeUpCheck.takeIf { off.wakeUpCheck == null })
    }

    /** Turns an alarm just turned off on again, but for its next occurrence. */
    fun skipNextInstead(state: SchedulerState, turnedOff: TurnedOff, now: Long): SchedulerState {
        val alarmId = turnedOff.activation.alarmId
        if (state.alarm(alarmId) == null || state.activation(alarmId) != null) return state
        val restored = state.with(turnedOff.activation).copy(
            occurrences = state.occurrences + turnedOff.occurrence,
            jobs = state.jobs + turnedOff.jobs,
            wakeUpCheck = state.wakeUpCheck ?: turnedOff.wakeUpCheck,
        )
        return skipNext(restored, alarmId, now)
    }

    /** The alarms still to ring, or ringing, that match a [search] made by another app. */
    fun find(state: SchedulerState, search: AlarmSearch): List<Alarm> {
        val nextRings = state.alarms.filter { !it.silent }.mapNotNull { alarm ->
            (state.ring(alarm.id)?.at ?: state.ringsAt(alarm.id))?.let { alarm to it }
        }
        return when (search) {
            AlarmSearch.Any -> nextRings
            AlarmSearch.Next -> listOfNotNull(nextRings.minByOrNull { it.second })
            is AlarmSearch.At -> nextRings.filter { occurrenceTime(state, it.first) == search.time }
            is AlarmSearch.Labelled -> nextRings.filter { it.first.label.contains(search.label, ignoreCase = true) }
        }.map { it.first }
    }

    /** Dismisses the alarms that ring or are snoozed. Skips the next occurrence of the others, or turns them off if they ring once. */
    fun cancelNext(state: SchedulerState, alarmIds: Collection<Long>, now: Long): SchedulerState {
        // Sorted out first, since dismissing one also dismisses those that ring with it.
        val (ringing, planned) = alarmIds.partition { state.ring(it) != null }
        val dismissed = ringing.fold(state) { current, id -> dismiss(current, id, now) }
        return planned.fold(dismissed) { current, id -> skipNext(current, id, now) }
    }

    private fun skipNext(state: SchedulerState, alarmId: Long, now: Long): SchedulerState {
        val alarm = state.alarm(alarmId) ?: return state
        val next = state.occurrence(alarmId) ?: return state
        return if (alarm.repeats) pause(state, alarmId, next.date.plusDays(1), now) else setEnabled(state, alarmId, enabled = false, now)
    }

    /** Turns an alarm on, its occurrences before [resumeOn], if any, being skipped. */
    fun pause(state: SchedulerState, alarmId: Long, resumeOn: LocalDate?, now: Long): SchedulerState {
        val alarm = state.alarm(alarmId) ?: return state
        return save(state, alarm, now, Pause(resumeOn))
    }

    /** Pauses every repeating alarm that is on until [resumeOn], or later for those already paused for longer. */
    fun pauseAll(state: SchedulerState, resumeOn: LocalDate, now: Long): SchedulerState =
        state.activations.filter { state.alarm(it.alarmId)?.repeats == true }.fold(state.copy(resumeOn = resumeOn)) { current, activation ->
            pause(current, activation.alarmId, maxOf(resumeOn, activation.resumeOn ?: resumeOn), now)
        }

    /** Ends the pause of every alarm, but not the longer one that some of them had. */
    fun resumeAll(state: SchedulerState, now: Long): SchedulerState =
        state.activations.filter { it.resumeOn == state.resumeOn }.fold(state.copy(resumeOn = null)) { current, activation ->
            pause(current, activation.alarmId, resumeOn = null, now)
        }

    /** The resume date that skips the next [count] occurrences, whatever the current pause. */
    fun resumeAfterSkipping(state: SchedulerState, alarm: Alarm, count: Int, now: Long): LocalDate? {
        val activation = (state.activation(alarm.id) ?: Activation(alarm.id)).copy(resumeOn = null)
        val last = (1..count).fold(null as LocalDate?) { previous, _ ->
            nextDate(alarm, activation, previous?.let { alarmTimeOn(alarm, activation, it) } ?: now, previous) ?: return null
        }
        return last?.plusDays(1)
    }

    fun delete(state: SchedulerState, alarmId: Long): SchedulerState = state.copy(
        alarms = state.alarms.filterNot { it.id == alarmId },
        occurrences = state.occurrences.filterNot { it.alarmId == alarmId },
        rings = state.rings.filterNot { it.alarmId == alarmId },
        jobs = state.jobs.filterNot { it.alarmId == alarmId },
    ).withoutActivationOf(alarmId).withoutCheckOf(alarmId)

    /**
     * Replaces every alarm by the [imported] ones, under new ids and as paused as they were. Those that ring once and whose time passed
     * since [exportedAt] are turned off rather than planned again.
     */
    fun replaceAll(state: SchedulerState, imported: AlarmSet, exportedAt: Long, now: Long): SchedulerState {
        val alarms = imported.alarms.mapIndexed { index, alarm -> alarm.copy(id = state.lastId + 1 + index) }
        val activations = imported.alarms.zip(alarms).mapNotNull { (exported, alarm) ->
            val activation = imported.activations.firstOrNull { it.alarmId == exported.id } ?: return@mapNotNull null
            val passed = !alarm.repeats && nextDate(alarm, activation, exportedAt)?.let { alarmTimeOn(alarm, activation, it) <= now } == true
            if (passed) null else activation.copy(alarmId = alarm.id)
        }
        val replaced = SchedulerState(alarms, activations, lastId = state.lastId + alarms.size, resumeOn = imported.resumeOn)
        return alarms.fold(replaced) { current, alarm -> replan(current, alarm.id, now) }
    }

    /**
     * Recomputes the next occurrence of an alarm. Cues of occurrences whose alarm time has passed or that were
     * dismissed early stay, since only the next occurrence is affected. An early ring stops with the occurrence it announces.
     */
    fun replan(state: SchedulerState, alarmId: Long, now: Long): SchedulerState {
        val planned = replanOccurrence(state, alarmId, now)
        val alarmTime = planned.occurrence(alarmId)?.alarmTime
        return planned.copy(rings = planned.rings.filterNot { it.alarmId == alarmId && it.isEarly && (it.alarmTime != alarmTime || planned.ringingOptions(it) == null) })
    }

    private fun replanOccurrence(state: SchedulerState, alarmId: Long, now: Long): SchedulerState {
        val activation = state.activation(alarmId)
        val cleared = state.copy(
            occurrences = state.occurrences.filterNot { it.alarmId == alarmId },
            jobs = state.jobs.filterNot { it.alarmId == alarmId && it.occurrenceAlarmTime > now && it.occurrenceAlarmTime != activation?.dismissedEarly },
        )
        if (activation == null) return cleared
        val alarm = cleared.alarm(alarmId) ?: return cleared
        val date = nextDate(alarm, activation, now) ?: return cleared
        return cleared.withOccurrence(alarm, occurrence(alarm, activation, date, now))
    }

    /** The alarm time of an alarm's next occurrence has come. */
    private fun tick(state: SchedulerState, alarmId: Long, now: Long): Transition {
        val occurrence = state.occurrence(alarmId)?.takeIf { it.alarmTime <= now + TOLERANCE } ?: return Transition(state)
        val alarm = state.alarm(alarmId)
            ?: return Transition(state.copy(occurrences = state.occurrences - occurrence))

        val ended = state.copy(occurrences = state.occurrences - occurrence).withoutEarlyRingOf(alarmId)
        val ring = Ring(alarmId, occurrence.alarmTime, occurrence.cuesEnabled, RingState.RINGING, now)
        val transition = if (alarm.silent) Transition(ended) else ringOrMiss(ended, ring, occurrence.alarmTime)
        return transition.then { Transition(planFollowing(it, alarm, occurrence, now)) }
    }

    /** Rings for the last early ring that came, which replaces any earlier one. Nothing is missed without it, since the alarm is still to ring. */
    private fun ringEarly(state: SchedulerState, alarmId: Long, now: Long): SchedulerState {
        val occurrence = state.occurrence(alarmId) ?: return state
        val (ring, at) = state.earlyRingsLeft(alarmId).lastOrNull { (_, at) -> at <= now + TOLERANCE } ?: return state
        val rung = state.copy(occurrences = state.occurrences.map { if (it == occurrence) it.copy(earlyRingsAfter = maxOf(now, at)) else it })
        if (now - at >= ring.options.ringLength) return rung.withoutEarlyRingOf(alarmId)
        return startRinging(rung, Ring(alarmId, occurrence.alarmTime, cuesEnabled = false, RingState.RINGING, now, earlyRingId = ring.id))
    }

    private fun SchedulerState.withoutEarlyRingOf(alarmId: Long) = copy(rings = rings.filterNot { it.alarmId == alarmId && it.isEarly })

    /** Plans the occurrence after [ended], or turns off an alarm that rings once: turning it on again must plan the same occurrence. */
    private fun planFollowing(state: SchedulerState, alarm: Alarm, ended: Occurrence, now: Long, dismissedEarly: Long? = null): SchedulerState {
        if (!alarm.repeats) return state.withoutActivationOf(alarm.id)
        // An occurrence is never planned before the resume date, which is thus over.
        val changedTimes = state.activation(alarm.id)?.changedTimes.orEmpty().filter { it.date >= ended.date }
        val activation = Activation(alarm.id, dismissedEarly = dismissedEarly, changedTimes = changedTimes)
        val activated = state.with(activation)
        val date = nextDate(alarm, activation, maxOf(now, ended.alarmTime), ended.date) ?: return activated
        return activated.withOccurrence(alarm, occurrence(alarm, activation, date, now))
    }

    /** Snoozes an alarm that rings, and those that ring with it for as long, or until the ring that replaces an early one. */
    fun snooze(state: SchedulerState, alarmId: Long, now: Long): SchedulerState {
        val ring = state.ring(alarmId)?.takeIf { it.state == RingState.RINGING } ?: return state
        val options = state.ringingOptions(ring) ?: return state.copy(rings = state.rings - ring)
        val until = now + options.snoozeMinutes * MINUTE
        fun end(ring: Ring) = if (ring.isEarly) minOf(until, state.ringsAt(ring.alarmId) ?: until) else until
        return state.copy(rings = state.rings.map { if (it.state == RingState.RINGING) it.copy(state = RingState.SNOOZED, at = end(it)) else it })
    }

    private fun endSnooze(state: SchedulerState, alarmId: Long, now: Long): Transition {
        val ring = state.ring(alarmId)?.takeIf { it.state == RingState.SNOOZED && it.at <= now + TOLERANCE } ?: return Transition(state)
        val others = state.copy(rings = state.rings - ring)
        return ringOrMiss(others, ring.copy(state = RingState.RINGING, at = now), ring.at)
    }

    /** Starts a [ring], or misses it if it would be over by now, had it started when it was [due]. */
    private fun ringOrMiss(state: SchedulerState, ring: Ring, due: Long): Transition {
        val options = state.ringingOptions(ring) ?: return Transition(state)
        return if (ring.at - due < options.ringLength) Transition(startRinging(state, ring)) else miss(state, ring.copy(at = due), ring.at)
    }

    /**
     * Ends a [ring] that nobody stopped. An early one is not missed, since the alarm is still to ring. The cues are counted from when
     * it stopped ringing, or would have with the phone on.
     */
    private fun miss(state: SchedulerState, ring: Ring, now: Long): Transition {
        val ended = state.copy(rings = state.rings - ring)
        if (ring.isEarly) return Transition(ended)
        val alarm = state.alarm(ring.alarmId) ?: return Transition(ended)
        val jobs = if (ring.cuesEnabled) jobs(alarm, Anchor.MISSED, ring.alarmTime, minOf(now, ring.at + alarm.ringingOptions.ringLength)) else emptyList()
        return Transition(ended.copy(jobs = ended.jobs + jobs), listOf(Missed(alarm.id, alarm.label)))
    }

    /** Dismisses an alarm that is snoozed, or that rings and then those that ring with it. */
    fun dismiss(state: SchedulerState, alarmId: Long, now: Long): SchedulerState {
        val ring = state.ring(alarmId) ?: return state
        val dismissed = if (ring.state == RingState.RINGING) state.rings.filter { it.state == RingState.RINGING } else listOf(ring)
        val jobs = dismissed.filter { it.cuesEnabled && !it.dismissedBefore }.flatMap { ended -> state.alarm(ended.alarmId)?.let { jobs(it, Anchor.DISMISSAL, ended.alarmTime, now) }.orEmpty() }
        val check = dismissed.mapNotNull { wakeUpCheck(state, it, now) }.minByOrNull { it.askAt } ?: state.wakeUpCheck
        return state.copy(rings = state.rings - dismissed.toSet(), jobs = state.jobs + jobs, wakeUpCheck = check)
    }

    private fun wakeUpCheck(state: SchedulerState, dismissed: Ring, now: Long): WakeUpCheck? {
        val alarm = state.alarm(dismissed.alarmId)?.takeIf { it.wakeUpCheckMinutes > 0 && !dismissed.isEarly } ?: return null
        val askAt = now + alarm.wakeUpCheckMinutes * MINUTE
        return WakeUpCheck(alarm.id, dismissed.alarmTime, askAt, askAt + ANSWER_TIME, since = dismissed.since, cuesEnabled = dismissed.cuesEnabled)
    }

    fun confirmUp(state: SchedulerState): Transition = confirmUp(state, Outcome.UP)

    /** The user was found to be up at [at] by Home Assistant, which only counts if the alarm had begun to ring. */
    fun confirmUpFromHomeAssistant(state: SchedulerState, at: Long): Transition =
        if (state.wakeUpCheck?.let { at >= it.since } == true) confirmUp(state, Outcome.UP_IN_HOME_ASSISTANT) else Transition(state)

    private fun confirmUp(state: SchedulerState, outcome: Outcome): Transition {
        val check = state.wakeUpCheck ?: return Transition(state)
        return Transition(state.copy(wakeUpCheck = null), checked = listOf(CheckedWakeUp(state.alarm(check.alarmId)?.label.orEmpty(), outcome)))
    }

    /** Asks whether the user is up once it is time to, then rings again if they did not answer. */
    private fun followWakeUpCheck(state: SchedulerState, now: Long): Transition {
        val check = state.wakeUpCheck?.takeIf { it.askAt <= now + TOLERANCE } ?: return Transition(state)
        if (check.ringsAt > now + TOLERANCE) return Transition(state.copy(wakeUpCheck = check.copy(asked = true)))
        val ended = state.copy(wakeUpCheck = null)
        val alarm = state.alarm(check.alarmId) ?: return Transition(ended)
        val checked = listOf(CheckedWakeUp(alarm.label, Outcome.NOT_UP, check.failure))
        return when {
            // Edited to ring again meanwhile, which is a new occurrence with its own cues.
            state.ring(alarm.id) != null -> Transition(ended, checked = checked)
            else -> {
                val ring = Ring(alarm.id, check.alarmTime, check.cuesEnabled, RingState.RINGING, now, dismissedBefore = true)
                Transition(ended, checked = checked).then { ringOrMiss(it, ring, check.ringsAt) }
            }
        }
    }

    private fun SchedulerState.withoutCheckOf(alarmId: Long) = if (wakeUpCheck?.alarmId == alarmId) copy(wakeUpCheck = null) else this

    /** Whether the next occurrence is close enough to be dismissed before it rings: it may have begun, or begins soon. */
    fun canDismissEarly(state: SchedulerState, alarmId: Long, now: Long): Boolean {
        val alarm = state.alarm(alarmId)?.takeIf { !it.silent } ?: return false
        val alarmTime = state.occurrence(alarmId)?.alarmTime ?: return false
        return now < alarmTime && now >= minOf(occurrenceStart(alarm, alarmTime), alarmTime - EARLY_DISMISSAL)
    }

    /**
     * Dismisses the next occurrence before its alarm time, with its early rings. Its alarm-time cues still to come keep their time,
     * and the cues named in [cancelledCues] are not sent.
     */
    fun dismissEarly(state: SchedulerState, alarmId: Long, now: Long, cancelledCues: Set<String> = emptySet()): SchedulerState {
        if (!canDismissEarly(state, alarmId, now)) return state
        val alarm = state.alarm(alarmId) ?: return state
        val occurrence = state.occurrence(alarmId) ?: return state
        val jobs = if (occurrence.cuesEnabled) jobs(alarm, Anchor.DISMISSAL, occurrence.alarmTime, now) else emptyList()
        val dismissed = state.copy(
            occurrences = state.occurrences - occurrence,
            jobs = (state.jobs + jobs).filterNot { it.alarmId == alarmId && it.occurrenceAlarmTime == occurrence.alarmTime && it.cueName in cancelledCues },
        ).withoutEarlyRingOf(alarmId)
        return planFollowing(dismissed, alarm, occurrence, now, dismissedEarly = occurrence.alarmTime)
    }

    private fun jobs(alarm: Alarm, anchor: Anchor, alarmTime: Long, anchorTime: Long): List<CueJob> =
        alarm.cues.filter { it.anchor == anchor }.map { job(alarm, it, alarmTime, anchorTime) }

    private fun job(alarm: Alarm, cue: Cue, alarmTime: Long, anchorTime: Long): CueJob {
        val fireAt = anchorTime + cue.offsetMinutes * MINUTE
        return CueJob(newJobId(), alarm.id, alarmTime, alarm.label, cue.name, fireAt, fireAt + cue.retryWindowMinutes * MINUTE)
    }

    /** An alarm that rings under another one can still be dismissed with it, so it is only missed once that one stops. */
    private fun endRinging(state: SchedulerState, now: Long): Transition {
        if (state.ringing?.let { hasRungLongEnough(state, it, now) } != true) return Transition(state)
        val over = state.rings.filter { it.state == RingState.RINGING && hasRungLongEnough(state, it, now) }
        return over.fold(Transition(state)) { transition, ring -> transition.then { miss(it, ring, now) } }
    }

    private fun hasRungLongEnough(state: SchedulerState, ring: Ring, now: Long): Boolean =
        state.ringingOptions(ring).let { it == null || now + TOLERANCE - ring.at >= it.ringLength }

    /** Catches up with everything that came since the last change: alarm times, snooze ends, time zone and clock changes. */
    fun reconcile(state: SchedulerState, now: Long): Transition {
        // First, since an alarm time of the previous time zone may be past while the one of the current zone is still to come.
        val planned = state.occurrences.filter { isOutdated(state, it, now) }.fold(state) { current, occurrence ->
            val withoutItsCues = current.copy(jobs = current.jobs.filterNot { it.alarmId == occurrence.alarmId && it.occurrenceAlarmTime == occurrence.alarmTime })
            replan(withoutItsCues, occurrence.alarmId, now)
        }
        val rings = planned.rings.map { if (it.state == RingState.RINGING && now < it.at - CLOCK_CORRECTION) it.copy(at = now, since = minOf(it.since, now)) else it }
        val occurrences = planned.occurrences.map {
            val setBack = now < it.earlyRingsAfter - CLOCK_CORRECTION && planned.alarm(it.alarmId)?.earlyRings?.isNotEmpty() == true
            if (setBack) it.copy(earlyRingsAfter = now) else it
        }
        // Before anything else rings, which would keep it from being missed.
        var transition = endRinging(planned.copy(occurrences = occurrences, rings = rings, resumeOn = planned.pausedUntil(localDate(now))), now)
        planned.occurrences.filter { it.alarmTime <= now + TOLERANCE }.sortedBy { it.alarmTime }.forEach { occurrence ->
            transition = transition.then { tick(it, occurrence.alarmId, now) }
        }
        // Those of the occurrences just planned are still to come.
        occurrences.filter { it.alarmTime > now + TOLERANCE }.forEach { occurrence ->
            transition = transition.then { Transition(ringEarly(it, occurrence.alarmId, now)) }
        }
        transition.state.rings.forEach { ring -> transition = transition.then { endSnooze(it, ring.alarmId, now) } }
        return transition.then { followWakeUpCheck(it, now) }
    }

    /** True when the time zone moved its alarm time, or when the clock was set back before an earlier occurrence. */
    private fun isOutdated(state: SchedulerState, occurrence: Occurrence, now: Long): Boolean {
        val alarm = state.alarm(occurrence.alarmId) ?: return false
        val activation = state.activation(occurrence.alarmId) ?: return false
        if (alarmTimeOn(alarm, activation, occurrence.date) != occurrence.alarmTime) return true
        return now < occurrence.plannedAt - CLOCK_CORRECTION && nextDate(alarm, activation, now) != occurrence.date
    }

    /**
     * Drops expired cues and returns the cues to publish now. Claimed cues are put off by [CLAIM_LEASE],
     * so they are tried again if the process dies before reporting their delivery.
     */
    fun claimDue(state: SchedulerState, now: Long): Pair<SchedulerState, ClaimedCues> {
        val due = state.jobs.filter { it.nextAttemptAt <= now }
        val (expired, toPublish) = due.partition { now > it.deadline }
        val claimed = toPublish.mapTo(mutableSetOf()) { it.id }
        val jobs = (state.jobs - expired.toSet()).map { job ->
            if (job.id in claimed) job.copy(nextAttemptAt = minOf(now + CLAIM_LEASE, job.deadline)) else job
        }
        return state.copy(jobs = jobs) to ClaimedCues(toPublish, expired)
    }

    /** Settles the [claimed] cues: a cue replanned away meanwhile still counts as published if it was. */
    fun reportDelivery(state: SchedulerState, claimed: List<CueJob>, delivered: Set<String>, failure: SendFailure?, now: Long): Pair<SchedulerState, SettledCues> {
        val dropped = mutableListOf<CueJob>()
        val failed = claimed.mapTo(mutableSetOf()) { it.id } - delivered
        val jobs = state.jobs.mapNotNull { job ->
            when (job.id) {
                in delivered -> null
                in failed -> if (now >= job.deadline) {
                    null.also { dropped += job.copy(failure = failure) }
                } else {
                    val attempts = job.attempts + 1
                    job.copy(attempts = attempts, nextAttemptAt = minOf(now + retryDelay(attempts), job.deadline), failure = failure)
                }
                else -> job
            }
        }
        return state.copy(jobs = jobs) to SettledCues(claimed.filter { it.id in delivered }, dropped)
    }

    private fun occurrence(alarm: Alarm, activation: Activation, date: LocalDate, now: Long): Occurrence {
        val alarmTime = alarmTimeOn(alarm, activation, date)
        return Occurrence(alarm.id, date, alarmTime, cuesEnabled = occurrenceStart(alarm, alarmTime) > now, plannedAt = now)
    }

    private fun SchedulerState.with(activation: Activation): SchedulerState =
        copy(activations = activations.filterNot { it.alarmId == activation.alarmId } + activation)

    private fun SchedulerState.withoutActivationOf(alarmId: Long): SchedulerState =
        copy(activations = activations.filterNot { it.alarmId == alarmId })

    private fun SchedulerState.withOccurrence(alarm: Alarm, occurrence: Occurrence): SchedulerState {
        val jobs = if (occurrence.cuesEnabled) jobs(alarm, Anchor.ALARM_TIME, occurrence.alarmTime, occurrence.alarmTime) else emptyList()
        return copy(occurrences = occurrences + occurrence, jobs = this.jobs + jobs)
    }

    /** Added last, so that the phone sounds for it. */
    private fun startRinging(state: SchedulerState, ring: Ring): SchedulerState =
        state.copy(rings = state.rings.filterNot { it.alarmId == ring.alarmId } + ring)

    companion object {
        const val MINUTE = 60_000L
        const val CLAIM_LEASE = 2 * MINUTE

        /** How long before its alarm time an occurrence can be dismissed, unless its first cue is sent earlier. */
        const val EARLY_DISMISSAL = EarlyRing.MAX_MINUTES * MINUTE

        /** How long the user has to confirm that they are up. */
        const val ANSWER_TIME = 2 * MINUTE

        /** Leaves time to hear from Home Assistant that the user is up before asking them. */
        const val LISTENING_AHEAD = 15_000L

        /** AlarmManager may deliver slightly early; within this margin an alarm time counts as come. */
        const val TOLERANCE = 2_000L

        /** The clock being set back by less is a synchronization, which must neither ring an alarm again nor start its sound over. */
        const val CLOCK_CORRECTION = MINUTE

        fun retryDelay(attempts: Int): Long = minOf(15_000L shl (attempts - 1).coerceIn(0, 2), 60_000L)
    }
}
