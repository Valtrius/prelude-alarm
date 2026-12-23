package com.preludealarm.android.schedule

import com.preludealarm.android.delivery.SendFailure
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.schedule.Planner.Companion.MINUTE
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class WakeUpTest {
    private val planner = Planner(ZoneOffset.UTC)

    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 12, day, hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()

    private val alarm = Alarm(1, 7, 30, days = (1..7).toSet())
    private val evening = at(20, 22)
    private val alarmTime = at(21, 7, 30)

    private fun saved(alarm: Alarm) = planner.save(SchedulerState(), alarm, evening)
    private fun occurrence(at: Long, rings: Boolean = true) = WakeUp(AlarmReceiver.ACTION_TICK, 1, at, rings)

    @Test
    fun `wakes up for the next occurrence, without an alarm clock when it is silent`() {
        assertEquals(listOf(occurrence(alarmTime)), saved(alarm).wakeUps)
        assertEquals(listOf(occurrence(alarmTime, rings = false)), saved(alarm.copy(silent = true)).wakeUps)
        assertEquals(listOf(occurrence(at(23, 7, 30))), planner.pause(saved(alarm), 1, LocalDate.of(2026, 12, 23), evening).wakeUps)
        assertEquals(emptyList<WakeUp>(), planner.setEnabled(saved(alarm), 1, false, evening).wakeUps)
        assertEquals(emptyList<WakeUp>(), planner.delete(saved(alarm), 1).wakeUps)
    }

    @Test
    fun `wakes up at the end of a snooze besides the next occurrence`() {
        val ringing = planner.reconcile(saved(alarm), alarmTime).state
        val next = occurrence(at(22, 7, 30))
        val snoozed = planner.snooze(ringing, 1, alarmTime)
        assertEquals(listOf(next, WakeUp(AlarmReceiver.ACTION_SNOOZE_END, 1, alarmTime + 10 * MINUTE, rings = true)), snoozed.wakeUps)
    }

    @Test
    fun `wakes up when an alarm has rung long enough, then for the one under it`() {
        fun ringEnd(alarmId: Long, at: Long) = WakeUp(AlarmReceiver.ACTION_RING_END, alarmId, at, rings = false)
        val long = Alarm(2, 7, 25, ringMinutes = 20)
        val before = planner.reconcile(planner.save(saved(alarm.copy(days = emptySet())), long, evening), at(21, 7, 25)).state
        val both = planner.reconcile(before, alarmTime).state
        assertEquals(listOf(ringEnd(1, at(21, 7, 40))), both.wakeUps)
        val under = planner.reconcile(both, at(21, 7, 40)).state
        assertEquals(listOf(ringEnd(2, at(21, 7, 45))), under.wakeUps)
        assertEquals(emptyList<WakeUp>(), planner.reconcile(under, at(21, 7, 45)).state.wakeUps)
    }

    @Test
    fun `wakes up to ask whether the user is up, and from the dismissal on to ring again`() {
        val ringing = planner.reconcile(saved(alarm.copy(wakeUpCheckMinutes = 5)), alarmTime).state
        val waiting = planner.dismiss(ringing, 1, alarmTime)
        val ring = WakeUp(AlarmReceiver.ACTION_CHECK_END, 1, at(21, 7, 37), rings = true)
        val next = occurrence(at(22, 7, 30))
        val listen = WakeUp(AlarmReceiver.ACTION_LISTEN, 1, at(21, 7, 35) - Planner.LISTENING_AHEAD, rings = false)
        assertEquals(listOf(next, listen, WakeUp(AlarmReceiver.ACTION_CHECK, 1, at(21, 7, 35), rings = false), ring), waiting.wakeUps)
        assertEquals(listOf(next, ring), planner.reconcile(waiting, at(21, 7, 35)).state.wakeUps)
        assertEquals(listOf(next), planner.confirmUp(waiting).state.wakeUps)
    }

    @Test
    fun `wakes up once for the first cue to send or to retry`() {
        fun delivery(at: Long) = WakeUp(AlarmReceiver.ACTION_DELIVER, 0, at, rings = false)
        val state = saved(alarm.copy(cues = listOf(Cue(1, "heating", Anchor.ALARM_TIME, -30), Cue(2, "lights", Anchor.ALARM_TIME, 5))))
        assertEquals(listOf(occurrence(alarmTime), delivery(at(21, 7))), state.wakeUps)

        val (claimedState, claimed) = planner.claimDue(state, at(21, 7))
        val failed = planner.reportDelivery(claimedState, claimed.due, emptySet(), SendFailure.UNREACHABLE, at(21, 7)).first
        assertEquals(listOf(occurrence(alarmTime), delivery(at(21, 7) + 15_000)), failed.wakeUps)
    }
}
