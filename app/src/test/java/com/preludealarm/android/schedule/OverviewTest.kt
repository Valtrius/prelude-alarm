package com.preludealarm.android.schedule

import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.ChangedTime
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.EarlyRing
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.schedule.Condition.Action
import com.preludealarm.android.schedule.Condition.Mode
import com.preludealarm.android.schedule.Condition.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class OverviewTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val planner = Planner(zone)

    // 2026-12-21 is a Monday.
    private fun at(day: Int, hour: Int, minute: Int = 0) =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun day(day: Int) = LocalDate.of(2026, 12, day)

    private val alarm = Alarm(1, 7, 30, days = (1..7).toSet(), wakeUpCheckMinutes = 10, earlyRings = listOf(EarlyRing(1, 20)))
    private val evening = at(20, 22)
    private val saved = planner.save(SchedulerState(lastId = 1), alarm, evening)

    private fun SchedulerState.at(now: Long) = planner.reconcile(this, now).state

    private fun condition(state: SchedulerState, now: Long): Triple<Mode, Status?, Action?> =
        planner.condition(state, state.alarm(1)!!, now).let { Triple(it.mode, it.status, it.action) }

    @Test
    fun `tells the day an alarm rings unless it is today, and offers to dismiss it once it is close`() {
        assertEquals(Triple(Mode.ON, Status.Rings(day(21)), null), condition(saved, evening))
        assertEquals(Triple(Mode.ON, null, null), condition(saved, at(21, 1)))
        assertEquals(Triple(Mode.ON, null, Action.DISMISS_EARLY), condition(saved, at(21, 7)))
        assertEquals(Triple(Mode.OFF, null, null), condition(planner.setEnabled(saved, 1, false, evening), evening))
    }

    @Test
    fun `tells when an alarm resumes, or that it sends no cue`() {
        assertEquals(Triple(Mode.PAUSED, Status.Resumes(day(24)), null), condition(planner.pause(saved, 1, day(24), evening), evening))
        val late = planner.save(SchedulerState(), alarm.copy(cues = listOf(Cue(1, "heating", Anchor.ALARM_TIME, -600))), evening)
        assertEquals(Triple(Mode.ON, Status.NoCues, Action.DISMISS_EARLY), condition(late, evening))
    }

    @Test
    fun `being up ends a snoozed early ring with its alarm, while any other snooze is dismissed`() {
        val early = planner.snooze(saved.at(at(21, 7, 10)), 1, at(21, 7, 11))
        assertEquals(Triple(Mode.ON, Status.Snoozed(at(21, 7, 21)), Action.DISMISS_EARLY), condition(early, at(21, 7, 12)))

        val ringing = planner.dismiss(early, 1, at(21, 7, 12)).at(at(21, 7, 30))
        assertEquals(Triple(Mode.ON, Status.Ringing, null), condition(ringing, at(21, 7, 30)))
        val snoozed = planner.snooze(ringing, 1, at(21, 7, 31))
        assertEquals(Triple(Mode.ON, Status.Snoozed(at(21, 7, 41)), Action.DISMISS), condition(snoozed, at(21, 7, 32)))
    }

    @Test
    fun `follows the wake-up check, even of an alarm that is over`() {
        val once = planner.save(SchedulerState(), alarm.copy(days = emptySet()), evening)
        val dismissed = planner.dismiss(once.at(at(21, 7, 30)), 1, at(21, 7, 31))
        assertEquals(Triple(Mode.OFF, Status.ChecksWakeUp(at(21, 7, 41)), Action.CONFIRM_UP), condition(dismissed, at(21, 7, 32)))
        val asked = dismissed.at(at(21, 7, 41))
        assertEquals(Triple(Mode.OFF, Status.RingsAgain(at(21, 7, 43)), Action.CONFIRM_UP), condition(asked, at(21, 7, 41)))
    }

    @Test
    fun `tells the changed time of an occurrence until it is over`() {
        val changed = planner.save(saved, AlarmEdit(alarm, changedTimes = listOf(ChangedTime(day(21), LocalTime.of(5, 0)))), evening)
        fun told(state: SchedulerState, now: Long) = planner.overview(state, now).alarms.single { it.alarm.id == 1L }.let { it.time to it.status }
        assertEquals(LocalTime.of(5, 0) to Status.RingsAtOtherTime(day(21), LocalTime.of(7, 30)), told(changed, evening))

        val snoozed = planner.snooze(changed.at(at(21, 5)), 1, at(21, 5, 1))
        assertEquals(LocalTime.of(5, 0) to Status.Snoozed(at(21, 5, 11)), told(snoozed, at(21, 5, 2)))
        val dismissed = planner.dismiss(snoozed, 1, at(21, 5, 2))
        assertEquals(LocalTime.of(5, 0) to Status.ChecksWakeUp(at(21, 5, 12)), told(dismissed, at(21, 5, 3)))
        assertEquals(LocalTime.of(7, 30) to Status.Rings(day(22)), told(planner.confirmUp(dismissed).state, at(21, 5, 4)))

        val other = planner.save(changed, Alarm(2, 6, 0), evening)
        assertEquals(listOf(1L, 2L), planner.overview(other, evening).alarms.map { it.alarm.id })
    }

    @Test
    fun `lists the alarms by time, with the pause of all of them`() {
        val once = Alarm(2, 6, 0)
        val state = planner.save(saved, once, evening)
        val overview = planner.overview(state, evening)
        assertEquals(listOf(2L, 1L), overview.alarms.map { it.alarm.id })
        assertTrue(overview.canPauseAll)
        assertNull(overview.pause)

        val paused = planner.pauseAll(state, day(24), evening)
        assertEquals(PauseOfAll(day(24), paused.occurrence(1)), planner.overview(paused, evening).pause)
        assertFalse(planner.overview(paused, evening).canPauseAll)
        assertFalse(planner.overview(planner.setEnabled(state, 1, false, evening), evening).canPauseAll)
    }
}
