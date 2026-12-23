package com.preludealarm.android.schedule

import com.preludealarm.android.model.RingState
import com.preludealarm.android.model.SchedulerState

/** A time at which the phone must wake up, identified by its [AlarmReceiver] action and its alarm, 0 for all of them. */
data class WakeUp(
    val action: String,
    val alarmId: Long,
    val at: Long,
    /** Uses an alarm clock, which Doze never delays but which shows up as the phone's next alarm. */
    val rings: Boolean,
)

/** Each alarm keeps its own wake-ups, so that failing to register one does not silence the others. */
val SchedulerState.wakeUps: List<WakeUp>
    get() = buildList {
        occurrences.forEach { add(WakeUp(AlarmReceiver.ACTION_TICK, it.alarmId, it.alarmTime, rings = alarm(it.alarmId)?.silent != true)) }
        occurrences.forEach { occurrence ->
            earlyRingsLeft(occurrence.alarmId).firstOrNull()?.let { (_, at) -> add(WakeUp(AlarmReceiver.ACTION_EARLY_RING, occurrence.alarmId, at, rings = true)) }
        }
        rings.filter { it.state == RingState.SNOOZED }.forEach { add(WakeUp(AlarmReceiver.ACTION_SNOOZE_END, it.alarmId, it.at, rings = true)) }
        ringing?.let { ring ->
            ringingOptions(ring)?.let { add(WakeUp(AlarmReceiver.ACTION_RING_END, ring.alarmId, ring.at + it.ringLength, rings = false)) }
        }
        wakeUpCheck?.let { check ->
            if (!check.asked) {
                add(WakeUp(AlarmReceiver.ACTION_LISTEN, check.alarmId, check.askAt - Planner.LISTENING_AHEAD, rings = false))
                add(WakeUp(AlarmReceiver.ACTION_CHECK, check.alarmId, check.askAt, rings = false))
            }
            // From the dismissal on, so that it rings even if the user could not be asked.
            add(WakeUp(AlarmReceiver.ACTION_CHECK_END, check.alarmId, check.ringsAt, rings = true))
        }
        jobs.minOfOrNull { it.nextAttemptAt }?.let { add(WakeUp(AlarmReceiver.ACTION_DELIVER, 0, it, rings = false)) }
    }
