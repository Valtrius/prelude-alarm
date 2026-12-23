package com.preludealarm.android.schedule

import com.preludealarm.android.model.Alarm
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
