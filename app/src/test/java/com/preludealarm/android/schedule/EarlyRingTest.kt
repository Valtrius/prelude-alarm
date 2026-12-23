package com.preludealarm.android.schedule

import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.EarlyRing
import com.preludealarm.android.model.RingState
import com.preludealarm.android.model.RingingOptions
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.schedule.Planner.Companion.MINUTE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

class EarlyRingTest {
    private val planner = Planner(ZoneOffset.UTC)

    // 2026-12-21 is a Monday.
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 12, day, hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()

    private val soft = RingingOptions(soundUri = "content://birds", snoozeMinutes = 5, ringMinutes = 5)
    private val alarm = Alarm(
        1, 7, 0, label = "Work", days = (1..7).toSet(), wakeUpCheckMinutes = 10,
        cues = listOf(Cue(1, "heating", Anchor.ALARM_TIME, -45), Cue(2, "coffee", Anchor.DISMISSAL, 0)),
        earlyRings = listOf(EarlyRing(1, 10, soft), EarlyRing(2, 20, soft)),
    )
    private val evening = at(20, 22)

    private fun saved(alarm: Alarm = this.alarm, now: Long = evening) = planner.save(SchedulerState(lastId = 1), alarm, now)
    private fun SchedulerState.at(now: Long) = planner.reconcile(this, now).state
    private val SchedulerState.wakeUpTimes get() = wakeUps.filter { it.action == AlarmReceiver.ACTION_EARLY_RING }.map { it.at }

    @Test
    fun `early rings ring one after the other, their own way, then the alarm does`() {
        val state = saved()
        assertEquals(at(21, 6, 40), state.ringsAt(1))
        assertEquals(at(21, 6, 40), state.nextRingAt)
        assertEquals(listOf(at(21, 6, 40)), state.wakeUpTimes)

        val first = state.at(at(21, 6, 40))
        assertEquals(2L, first.ringing!!.earlyRingId)
        assertEquals(soft, first.ringingOptions(first.ringing!!))
        assertEquals(LocalDate.of(2026, 12, 21), first.occurrence(1)!!.date)
        assertEquals(listOf(at(21, 6, 50)), first.wakeUpTimes)
        assertEquals(first, first.at(at(21, 6, 41)))

        val second = planner.dismiss(first, 1, at(21, 6, 41)).at(at(21, 6, 50))
        assertEquals(1L, second.ringing!!.earlyRingId)
        assertEquals(emptyList<Long>(), second.wakeUpTimes)

        val main = second.at(at(21, 7))
        assertFalse(main.rings.single().isEarly)
        assertEquals(alarm.ringingOptions, main.ringingOptions(main.ringing!!))
        assertEquals(listOf(at(22, 6, 40)), main.wakeUpTimes)
    }

    @Test
    fun `dismissing an early ring stops only that one, without its dismissal cues or wake-up check`() {
        val state = saved()
        val dismissed = planner.dismiss(state.at(at(21, 6, 40)), 1, at(21, 6, 41))
        assertTrue(dismissed.rings.isEmpty())
        assertEquals(state.jobs, dismissed.jobs)
        assertNull(dismissed.wakeUpCheck)
        assertEquals(at(21, 6, 50), dismissed.nextRingAt)

        val main = planner.dismiss(dismissed.at(at(21, 7)), 1, at(21, 7, 1))
        assertEquals(at(21, 7, 11), main.wakeUpCheck!!.askAt)
        assertEquals(1, main.jobs.count { it.cueName == "coffee" })
    }

    @Test
    fun `an early ring keeps its snooze, which gives way to the next ring`() {
        val ringing = saved().at(at(21, 6, 40))
        val snoozed = planner.snooze(ringing, 1, at(21, 6, 41))
        assertEquals(at(21, 6, 46), snoozed.ring(1)!!.at)
        val again = snoozed.at(at(21, 6, 46))
        assertEquals(RingState.RINGING, again.ring(1)!!.state)
        assertEquals(2L, again.ring(1)!!.earlyRingId)

        val over = planner.snooze(again, 1, at(21, 6, 48))
        assertEquals(at(21, 6, 50), over.ring(1)!!.at)
        assertEquals(1L, over.at(at(21, 6, 50)).rings.single().earlyRingId)
        val beforeAlarm = planner.snooze(over.at(at(21, 6, 50)), 1, at(21, 6, 54)).let { planner.snooze(it.at(at(21, 6, 59)), 1, at(21, 6, 59)) }
        assertEquals(at(21, 7), beforeAlarm.ring(1)!!.at)
        assertFalse(beforeAlarm.at(at(21, 7)).rings.single().isEarly)
    }

    @Test
    fun `an early ring that nobody stops is not missed, unlike the alarm`() {
        val ringing = saved().at(at(21, 6, 40))
        val ended = planner.reconcile(ringing, at(21, 6, 45))
        assertTrue(ended.state.rings.isEmpty())
        assertTrue(ended.missed.isEmpty())

        val snoozed = planner.snooze(ringing, 1, at(21, 6, 41))
        listOf(ringing, snoozed, saved()).forEach { state ->
            val late = planner.reconcile(state, at(21, 9))
            assertTrue(late.state.rings.isEmpty())
            assertEquals(listOf(Missed(1, "Work")), late.missed)
        }
    }

    @Test
    fun `a phone turned on late only rings for the last early ring, if it is recent enough`() {
        assertEquals(1L, saved().at(at(21, 6, 52)).rings.single().earlyRingId)
        val late = saved().at(at(21, 6, 57))
        assertTrue(late.rings.isEmpty())
        assertEquals(at(21, 7), late.nextRingAt)
        assertFalse(saved().at(at(21, 7, 1)).rings.single().isEarly)
    }

    @Test
    fun `being up ends the early rings and the alarm`() {
        val ringing = saved().at(at(21, 6, 40))
        val snoozed = planner.snooze(ringing, 1, at(21, 6, 41))
        listOf(saved(), ringing, snoozed).forEach { state ->
            assertTrue(planner.canDismissEarly(state, 1, at(21, 6, 43)))
            val up = planner.dismissEarly(state, 1, at(21, 6, 43))
            assertTrue(up.rings.isEmpty())
            assertEquals(at(22, 6, 40), up.nextRingAt)
            assertEquals(1, up.jobs.count { it.cueName == "coffee" })
        }
        val first = saved(alarm.copy(earlyRings = listOf(EarlyRing(1, EarlyRing.MAX_MINUTES)))).at(at(21, 5))
        assertTrue(planner.canDismissEarly(first, 1, at(21, 5)))
    }

    @Test
    fun `Home Assistant ends neither an early ring nor what follows it, even for the coming wake-up check`() {
        val ringing = saved().at(at(21, 6, 40))
        val dismissed = planner.dismiss(ringing, 1, at(21, 6, 41))
        listOf(saved(), ringing, planner.snooze(ringing, 1, at(21, 6, 41)), dismissed).forEach {
            assertEquals(Transition(it), planner.confirmUpFromHomeAssistant(it, at(21, 6, 45)))
        }
        val checked = planner.dismiss(dismissed.at(at(21, 7)), 1, at(21, 7, 1))
        assertEquals(checked, planner.confirmUpFromHomeAssistant(checked, at(21, 6, 45)).state)
        assertNull(planner.confirmUpFromHomeAssistant(checked, at(21, 7, 1)).state.wakeUpCheck)
    }

    @Test
    fun `an early ring stops with the occurrence it announces`() {
        val now = at(21, 6, 42)
        val snoozed = planner.snooze(saved().at(at(21, 6, 40)), 1, at(21, 6, 41))
        assertTrue(planner.setEnabled(snoozed, 1, false, now).rings.isEmpty())
        assertTrue(planner.pause(snoozed, 1, LocalDate.of(2026, 12, 22), now).rings.isEmpty())
        assertTrue(planner.save(snoozed, alarm.copy(silent = true, cues = emptyList()), now).rings.isEmpty())
        assertTrue(planner.save(snoozed, alarm.copy(hour = 8), now).rings.isEmpty())
        assertTrue(planner.save(snoozed, alarm.copy(earlyRings = alarm.earlyRings.take(1)), now).rings.isEmpty())
        assertEquals(snoozed.rings, planner.save(snoozed, alarm.copy(label = "Office"), now).rings)
    }

    @Test
    fun `an alarm saved between its early rings only has those left`() {
        assertEquals(at(21, 6, 50), saved(now = at(21, 6, 45)).nextRingAt)
        assertEquals(at(21, 7), saved(now = at(21, 6, 55)).nextRingAt)
    }

    @Test
    fun `early rings follow the date of the alarm across midnight and its pauses`() {
        val midnight = alarm.copy(hour = 0, minute = 5, days = setOf(1))
        assertEquals(at(27, 23, 45), saved(midnight, at(21, 12)).nextRingAt)
        assertEquals(at(23, 6, 40), planner.pause(saved(), 1, LocalDate.of(2026, 12, 23), evening).nextRingAt)
    }

    @Test
    fun `an alarm that rings once is turned off by its alarm time, not by its early rings`() {
        val early = saved(alarm.copy(days = emptySet())).at(at(21, 6, 40))
        assertNotNull(early.activation(1))
        assertNull(early.at(at(21, 7)).activation(1))
    }

    @Test
    fun `an early ring rings again if the clock is set back, but not if it is only synchronized`() {
        val dismissed = planner.dismiss(saved().at(at(21, 6, 40)), 1, at(21, 6, 41))
        assertTrue(dismissed.at(at(21, 6, 40) + MINUTE / 2).at(at(21, 6, 41)).rings.isEmpty())
        assertEquals(2L, dismissed.at(at(21, 6, 10)).at(at(21, 6, 40)).rings.single().earlyRingId)
    }

    @Test
    fun `a silent alarm has no early rings`() {
        val silent = saved(alarm.copy(silent = true, cues = emptyList()))
        assertNull(silent.nextRingAt)
        assertTrue(silent.wakeUpTimes.isEmpty())
        assertTrue(silent.at(at(21, 6, 40)).rings.isEmpty())
    }

    @Test
    fun `an early ring of another alarm rings over the one that rings, and is snoozed until its own next ring`() {
        val other = Alarm(2, 6, 45, snoozeMinutes = 30, ringMinutes = 20)
        val both = planner.save(saved(), other, evening).at(at(21, 6, 45)).at(at(21, 6, 50))
        assertEquals(1L, both.ringing!!.alarmId)
        val under = planner.save(saved(), other.copy(minute = 52), evening).at(at(21, 6, 50)).at(at(21, 6, 52))
        assertEquals(2L, under.ringing!!.alarmId)
        val snoozed = planner.snooze(under, 2, at(21, 6, 53))
        assertEquals(listOf(at(21, 7), at(21, 7, 23)), listOf(1L, 2L).map { snoozed.ring(it)!!.at })
    }

    @Test
    fun `other apps find the alarm by its alarm time, and cancel the early ring that rings or the whole occurrence`() {
        assertEquals(emptyList<Alarm>(), planner.find(saved(), AlarmSearch.At(LocalTime.of(6, 40))))
        assertEquals(listOf(alarm), planner.find(saved(), AlarmSearch.At(LocalTime.of(7, 0))))
        assertEquals(at(22, 6, 40), planner.cancelNext(saved(), listOf(1), at(21, 6)).nextRingAt)
        assertEquals(at(21, 6, 50), planner.cancelNext(saved().at(at(21, 6, 40)), listOf(1), at(21, 6, 41)).nextRingAt)
    }
}
