package com.preludealarm.android.schedule

import com.preludealarm.android.delivery.SendFailure
import com.preludealarm.android.log.Outcome
import com.preludealarm.android.model.Activation
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.ChangedTime
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.Pause
import com.preludealarm.android.model.RingState
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.schedule.Planner.Companion.MINUTE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class PlannerTest {
    private val zone = ZoneId.of("Europe/Paris")
    private var ids = 0
    private val planner = Planner(zone) { "job-${++ids}" }

    // 2026-12-21 is a Monday.
    private fun at(day: Int, hour: Int, minute: Int = 0) =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private val prepare = Cue(1, "heating", Anchor.ALARM_TIME, offsetMinutes = -30)
    private val coffee = Cue(2, "coffee", Anchor.DISMISSAL, offsetMinutes = 10)
    private val lights = Cue(3, "lights", Anchor.ALARM_TIME, offsetMinutes = 60)
    private val work = Alarm(1, 7, 30, label = "Work", days = setOf(1, 2, 3, 4, 5), cues = listOf(prepare, coffee, lights))

    private val alerting = work.copy(cues = work.cues + Cue(4, "siren", Anchor.MISSED, offsetMinutes = 0))

    private fun saved(alarm: Alarm = work, now: Long) = planner.save(SchedulerState(lastId = alarm.id), alarm, now)

    @Test
    fun `plans the next occurrence and its alarm-time cues`() {
        val state = saved(now = at(20, 22))
        val occurrence = state.occurrence(1)!!
        assertEquals(LocalDate.of(2026, 12, 21), occurrence.date)
        assertTrue(occurrence.cuesEnabled)
        assertEquals(listOf(at(21, 7), at(21, 8, 30)), state.jobs.map { it.fireAt }.sorted())
        assertEquals(at(21, 7) + 15 * MINUTE, state.jobs.single { it.cueName == "heating" }.deadline)
    }

    @Test
    fun `skips days the alarm does not repeat on`() {
        val state = saved(now = at(25, 8)) // Friday after the alarm time
        assertEquals(LocalDate.of(2026, 12, 28), state.occurrence(1)!!.date)
    }

    @Test
    fun `occurrence scheduled after its occurrence start rings but sends no cue`() {
        val state = saved(now = at(21, 7, 10))
        val occurrence = state.occurrence(1)!!
        assertEquals(LocalDate.of(2026, 12, 21), occurrence.date)
        assertFalse(occurrence.cuesEnabled)
        assertTrue(state.jobs.isEmpty())

        val ringing = planner.reconcile(state, at(21, 7, 30)).state
        assertEquals(RingState.RINGING, ringing.ring(1)!!.state)
        assertFalse(ringing.ring(1)!!.cuesEnabled)
        assertTrue(planner.dismiss(ringing, 1, at(21, 7, 31)).jobs.none { it.cueName == "coffee" })

        // The following occurrence is unaffected.
        val next = ringing.occurrence(1)!!
        assertEquals(LocalDate.of(2026, 12, 22), next.date)
        assertTrue(next.cuesEnabled)
        assertEquals(2, ringing.jobs.count { it.occurrenceAlarmTime == next.alarmTime })
    }

    @Test
    fun `an alarm time rings, plans the following occurrence and keeps pending cues of the one ringing`() {
        val state = saved(now = at(20, 22))
        val result = planner.reconcile(state, at(21, 7, 30)).state
        assertEquals(RingState.RINGING, result.ring(1)!!.state)
        assertEquals(LocalDate.of(2026, 12, 22), result.occurrence(1)!!.date)
        // Today's +60 cue is still due at 08:30; the 07:00 cue was not published in this test, so it stays too.
        assertTrue(result.jobs.any { it.fireAt == at(21, 8, 30) })
        assertTrue(result.jobs.any { it.fireAt == at(22, 7) })
    }

    @Test
    fun `snoozing does not move alarm-time cues and dismissal schedules dismissal cues`() {
        val ringing = planner.reconcile(saved(now = at(20, 22)), at(21, 7, 30)).state
        val snoozed = planner.snooze(ringing, 1, at(21, 7, 31))
        assertEquals(at(21, 7, 41), snoozed.ring(1)!!.at)
        assertEquals(ringing.jobs, snoozed.jobs)

        val again = planner.reconcile(snoozed, at(21, 7, 41)).state
        assertEquals(RingState.RINGING, again.ring(1)!!.state)

        val dismissed = planner.dismiss(again, 1, at(21, 7, 45))
        assertNull(dismissed.ring(1))
        val coffeeJob = dismissed.jobs.single { it.cueName == "coffee" }
        assertEquals(at(21, 7, 55), coffeeJob.fireAt)
    }

    @Test
    fun `an occurrence can be dismissed early from two hours before, or from its first cue`() {
        val state = saved(now = at(20, 22))
        assertFalse(planner.canDismissEarly(state, 1, at(21, 5, 29)))
        assertTrue(planner.canDismissEarly(state, 1, at(21, 5, 30)))
        assertFalse(planner.canDismissEarly(state, 1, at(21, 7, 30)))

        val earlyCue = saved(work.copy(cues = listOf(prepare.copy(offsetMinutes = -180))), at(20, 22))
        assertFalse(planner.canDismissEarly(earlyCue, 1, at(21, 4, 29)))
        assertTrue(planner.canDismissEarly(earlyCue, 1, at(21, 4, 30)))

        assertFalse(planner.canDismissEarly(saved(work.copy(silent = true, cues = listOf(prepare)), at(20, 22)), 1, at(21, 7)))
        assertEquals(state, planner.dismissEarly(state, 1, at(21, 5)))
    }

    @Test
    fun `an occurrence dismissed early does not ring, keeps its alarm-time cues and sends its dismissal cues`() {
        val state = saved(now = at(20, 22))
        val dismissed = planner.dismissEarly(state, 1, at(21, 6, 45))
        val today = dismissed.jobs.filter { it.occurrenceAlarmTime == at(21, 7, 30) }
        assertEquals(mapOf("heating" to at(21, 7), "lights" to at(21, 8, 30), "coffee" to at(21, 6, 55)), today.associate { it.cueName to it.fireAt })

        val next = dismissed.occurrence(1)!!
        assertEquals(LocalDate.of(2026, 12, 22), next.date)
        assertTrue(next.cuesEnabled)
        assertEquals(setOf(at(22, 7), at(22, 8, 30)), (dismissed.jobs - today.toSet()).map { it.fireAt }.toSet())

        val later = planner.reconcile(dismissed, at(21, 7, 30))
        assertTrue(later.state.rings.isEmpty())
        assertTrue(later.missed.isEmpty())
        assertEquals(RingState.RINGING, planner.reconcile(dismissed, at(22, 7, 30)).state.ring(1)!!.state)
    }

    @Test
    fun `cues cancelled with an early dismissal are not sent, except for the following occurrences`() {
        val dismissed = planner.dismissEarly(saved(now = at(20, 22)), 1, at(21, 7, 10), cancelledCues = setOf("lights", "coffee"))
        assertEquals(listOf("heating"), dismissed.jobs.filter { it.occurrenceAlarmTime == at(21, 7, 30) }.map { it.cueName })
        assertEquals(setOf("heating", "lights"), dismissed.jobs.filter { it.occurrenceAlarmTime == at(22, 7, 30) }.map { it.cueName }.toSet())

        val edited = planner.save(dismissed, dismissed.alarm(1)!!.copy(label = "Office"), at(21, 7, 15))
        assertEquals(1, edited.jobs.count { it.occurrenceAlarmTime == at(21, 7, 30) })
    }

    @Test
    fun `an occurrence scheduled after its occurrence start sends no cue when dismissed early`() {
        val dismissed = planner.dismissEarly(saved(now = at(21, 7, 10)), 1, at(21, 7, 15))
        assertTrue(dismissed.jobs.none { it.occurrenceAlarmTime == at(21, 7, 30) })
    }

    @Test
    fun `editing or skipping after an early dismissal does not bring the occurrence back`() {
        val dismissed = planner.dismissEarly(saved(now = at(20, 22)), 1, at(21, 7, 10))
        val alarm = dismissed.alarm(1)!!
        val edited = planner.save(dismissed, alarm.copy(label = "Office"), at(21, 7, 15))
        assertEquals(LocalDate.of(2026, 12, 22), edited.occurrence(1)!!.date)
        assertEquals(3, edited.jobs.count { it.occurrenceAlarmTime == at(21, 7, 30) })
        assertEquals(LocalDate.of(2026, 12, 23), planner.resumeAfterSkipping(dismissed, AlarmEdit(alarm), 1, at(21, 7, 15)))

        val moved = planner.save(dismissed, alarm.copy(hour = 8, minute = 0), at(21, 7, 15))
        assertEquals(at(21, 8), moved.occurrence(1)!!.alarmTime)
    }

    @Test
    fun `turning an alarm off and on again brings back the occurrence dismissed early`() {
        val dismissed = planner.dismissEarly(saved(now = at(20, 22)), 1, at(21, 6))
        val off = planner.setEnabled(dismissed, 1, false, at(21, 6, 5))
        assertTrue(off.jobs.isEmpty())
        val on = planner.setEnabled(off, 1, true, at(21, 6, 6))
        assertEquals(at(21, 7, 30), on.occurrence(1)!!.alarmTime)
        assertEquals(setOf("heating", "lights"), on.jobs.map { it.cueName }.toSet())
    }

    @Test
    fun `a one-time alarm dismissed early is turned off, and rings if turned on again`() {
        val dismissed = planner.dismissEarly(saved(work.copy(days = emptySet()), at(20, 22)), 1, at(21, 7, 10))
        assertNull(dismissed.activation(1))
        assertNull(dismissed.occurrence(1))
        assertEquals(3, dismissed.jobs.size)
        assertEquals(at(21, 7, 30), planner.setEnabled(dismissed, 1, true, at(21, 7, 11)).occurrence(1)!!.alarmTime)
    }

    @Test
    fun `an occurrence that rings out is missed and sends no dismissal cue`() {
        val ringing = planner.reconcile(saved(now = at(20, 22)), at(21, 7, 30))
        val timedOut = planner.reconcile(ringing.state, at(21, 7, 40))
        assertNull(timedOut.state.ring(1))
        assertEquals(listOf(Missed(1, "Work")), timedOut.missed)
        assertTrue(timedOut.state.jobs.none { it.cueName == "coffee" })
    }

    /** The times at which the cue sent if the alarm is missed is due. */
    private fun sirens(transition: Transition) = transition.state.jobs.filter { it.cueName == "siren" }.map { it.fireAt }

    @Test
    fun `a missed cue is sent once the alarm stops ringing on its own, snoozed or not`() {
        val ringing = planner.reconcile(saved(alerting, at(20, 22)), at(21, 7, 30))
        assertEquals(emptyList<Long>(), sirens(ringing))
        assertEquals(listOf(at(21, 7, 40)), sirens(planner.reconcile(ringing.state, at(21, 7, 40))))

        val again = planner.reconcile(planner.snooze(ringing.state, 1, at(21, 7, 32)), at(21, 7, 42))
        assertEquals(emptyList<Long>(), sirens(again))
        assertEquals(listOf(at(21, 7, 52)), sirens(planner.reconcile(again.state, at(21, 7, 52))))
    }

    @Test
    fun `no missed cue is sent for an alarm that is dismissed, even early, or whose cues are not`() {
        val planned = saved(alerting, at(20, 22))
        val dismissed = planner.dismiss(planner.reconcile(planned, at(21, 7, 30)).state, 1, at(21, 7, 31))
        val early = planner.dismissEarly(planned, 1, at(21, 7, 10))
        val withoutCues = planner.reconcile(saved(alerting, at(21, 7, 15)), at(21, 7, 30)).state
        listOf(dismissed, early, withoutCues).forEach { assertEquals(emptyList<Long>(), sirens(planner.reconcile(it, at(21, 7, 45)))) }
    }

    @Test
    fun `a missed cue is counted from when the alarm would have stopped if the phone was off`() {
        val planned = saved(alerting, at(20, 22))
        assertEquals(listOf(at(21, 7, 40)), sirens(planner.reconcile(planned, at(21, 9))))
        val snoozed = planner.snooze(planner.reconcile(planned, at(21, 7, 30)).state, 1, at(21, 7, 32))
        assertEquals(listOf(at(21, 7, 52)), sirens(planner.reconcile(snoozed, at(21, 9))))
    }

    @Test
    fun `an alarm dismissed then missed after its wake-up check sends its missed cue`() {
        val again = planner.reconcile(dismissed(alerting.copy(wakeUpCheckMinutes = 10)), at(21, 7, 43)).state
        val missed = planner.reconcile(again, at(21, 7, 53))
        assertEquals(listOf(at(21, 7, 53)), sirens(missed))
        assertEquals(1, missed.state.jobs.count { it.cueName == "coffee" })
        assertEquals(listOf(at(21, 7, 53)), sirens(planner.reconcile(dismissed(alerting.copy(wakeUpCheckMinutes = 10)), at(21, 9))))
    }

    @Test
    fun `alarms missed together each send their missed cue`() {
        val other = Alarm(2, 7, 30, label = "Other", days = setOf(1), cues = listOf(Cue(1, "siren", Anchor.MISSED, 5)))
        val ringing = planner.reconcile(planner.save(saved(alerting, at(20, 22)), other, at(20, 22)), at(21, 7, 30)).state
        val missed = planner.reconcile(ringing, at(21, 7, 40))
        assertEquals(setOf(at(21, 7, 40), at(21, 7, 45)), sirens(missed).toSet())
        assertEquals(setOf("Work", "Other"), missed.missed.map { it.label }.toSet())
    }

    @Test
    fun `a silent alarm never rings but sends its cues`() {
        val silent = work.copy(silent = true, cues = listOf(prepare, lights))
        val result = planner.reconcile(saved(silent, at(20, 22)), at(21, 7, 30)).state
        assertTrue(result.rings.isEmpty())
        assertEquals(LocalDate.of(2026, 12, 22), result.occurrence(1)!!.date)
    }

    @Test
    fun `a one-time alarm disables itself after its occurrence`() {
        val once = work.copy(days = emptySet())
        val result = planner.reconcile(saved(once, at(20, 22)), at(21, 7, 30)).state
        assertNull(result.activation(1))
        assertNull(result.occurrence(1))
        assertEquals(RingState.RINGING, result.ring(1)!!.state)
    }

    @Test
    fun `editing replaces cues of the next occurrence but keeps those of past ones`() {
        val ringing = planner.reconcile(saved(now = at(20, 22)), at(21, 7, 30)).state
        val dismissed = planner.dismiss(ringing, 1, at(21, 7, 32))
        val edited = planner.save(dismissed, work.copy(hour = 9, minute = 0), at(21, 7, 40))
        val today = at(21, 7, 30)
        assertEquals(setOf("heating", "lights", "coffee"), edited.jobs.filter { it.occurrenceAlarmTime == today }.map { it.cueName }.toSet())
        assertEquals(at(21, 9), edited.occurrence(1)!!.alarmTime)
        assertEquals(listOf(at(21, 8, 30), at(21, 10)), edited.jobs.filter { it.occurrenceAlarmTime == at(21, 9) }.map { it.fireAt }.sorted())
    }

    @Test
    fun `skipping the next occurrence drops its cues and resumes after it`() {
        val state = saved(now = at(20, 22))
        val resumeOn = planner.resumeAfterSkipping(state, AlarmEdit(work), 1, at(20, 22))
        assertEquals(LocalDate.of(2026, 12, 22), resumeOn)
        val skipped = planner.pause(state, 1, resumeOn!!, at(20, 22))
        assertEquals(LocalDate.of(2026, 12, 22), skipped.occurrence(1)!!.date)
        assertTrue(skipped.jobs.none { it.occurrenceAlarmTime == at(21, 7, 30) })
    }

    @Test
    fun `turning an alarm off can become skipping only its next occurrence, and turning it on brings that one back`() {
        val now = at(26, 10) // Saturday, before a Monday off
        val (off, turnedOff) = planner.turnOff(saved(now = now), 1, now)
        assertNull(off.activation(1))
        val skipped = planner.skipNextInstead(off, turnedOff!!, now)
        assertEquals(LocalDate.of(2026, 12, 29), skipped.occurrence(1)!!.date)
        assertTrue(skipped.activation(1)!!.isPaused(LocalDate.of(2026, 12, 28)))
        assertFalse(skipped.activation(1)!!.isPaused(LocalDate.of(2026, 12, 29)))
        assertEquals(LocalDate.of(2026, 12, 28), planner.setEnabled(skipped, 1, true, now).occurrence(1)!!.date)
    }

    @Test
    fun `skipping only the next occurrence keeps what is left of the previous one`() {
        val now = at(21, 7, 35)
        val checked = saved(work.copy(wakeUpCheckMinutes = 10), at(20, 22))
        val dismissed = planner.dismiss(planner.reconcile(checked, at(21, 7, 30)).state, 1, at(21, 7, 31))
        val early = planner.dismissEarly(checked, 1, at(21, 7, 10))
        listOf(dismissed to now, early to at(21, 7, 15)).forEach { (state, at) ->
            val (off, turnedOff) = planner.turnOff(state, 1, at)
            assertNull(off.wakeUpCheck)
            val skipped = planner.skipNextInstead(off, turnedOff!!, at)
            val cancelled = planner.cancelNext(state, listOf(1), at)
            assertEquals(LocalDate.of(2026, 12, 23), skipped.occurrence(1)!!.date)
            assertEquals(state.wakeUpCheck, skipped.wakeUpCheck)
            assertEquals(cancelled.activations, skipped.activations)
            fun left(state: SchedulerState) = state.jobs.filter { it.occurrenceAlarmTime == at(21, 7, 30) }.toSet()
            assertTrue(left(state).isNotEmpty())
            assertEquals(left(state), left(skipped))
        }
    }

    @Test
    fun `turning an alarm off cannot become a skip if it rings once, rings now or was turned on again`() {
        val now = at(20, 22)
        assertNull(planner.turnOff(saved(work.copy(days = emptySet()), now), 1, now).second)
        assertNull(planner.turnOff(planner.reconcile(saved(now = now), at(21, 7, 30)).state, 1, at(21, 7, 31)).second)
        val (off, turnedOff) = planner.turnOff(saved(now = now), 1, now)
        val on = planner.setEnabled(off, 1, true, now)
        assertEquals(on, planner.skipNextInstead(on, turnedOff!!, now))
    }

    @Test
    fun `skipping several occurrences counts only days the alarm rings on`() {
        val state = saved(now = at(20, 22))
        val resumeOn = planner.resumeAfterSkipping(state, AlarmEdit(work), 5, at(20, 22))
        assertEquals(LocalDate.of(2026, 12, 26), resumeOn)
        assertEquals(LocalDate.of(2026, 12, 28), planner.pause(state, 1, resumeOn!!, at(20, 22)).occurrence(1)!!.date)
    }

    @Test
    fun `pausing every alarm skips the repeating ones that are on until the date`() {
        val now = at(20, 22)
        val sport = Alarm(2, 8, 0, days = setOf(2))
        val off = Alarm(3, 9, 0, days = setOf(1))
        val once = Alarm(4, 10, 0)
        val longer = Alarm(5, 6, 0, days = setOf(1, 2, 3, 4, 5, 6, 7))
        val on = listOf(work, sport, off, once, longer).fold(SchedulerState(lastId = 5)) { current, alarm -> planner.save(current, alarm, now) }
        val state = planner.pause(planner.setEnabled(on, 3, false, now), 5, LocalDate.of(2026, 12, 30), now)

        val paused = planner.pauseAll(state, LocalDate.of(2026, 12, 23), now)
        val dates = listOf(23, 29, null, 21, 30).map { day -> day?.let { LocalDate.of(2026, 12, it) } }
        assertEquals(dates, (1L..5L).map { paused.occurrence(it)?.date })
        assertEquals(LocalDate.of(2026, 12, 23), paused.pausedUntil(LocalDate.of(2026, 12, 22)))
        assertNull(paused.pausedUntil(LocalDate.of(2026, 12, 23)))
        assertTrue(paused.jobs.none { it.occurrenceAlarmTime < at(23, 0) })

        val resumed = planner.resumeAll(paused, now)
        assertEquals(state.occurrences.toSet(), resumed.occurrences.toSet())
        assertNull(resumed.pausedUntil(LocalDate.of(2026, 12, 20)))
    }

    @Test
    fun `an occurrence that has started keeps the cues it has left until its alarm is edited`() {
        val evening = Cue(4, "evening", Anchor.ALARM_TIME, offsetMinutes = -10 * 60)
        val now = at(21, 22)
        val started = planner.pauseAll(saved(work.copy(cues = work.cues + evening), at(20, 12)), day(22), at(20, 13)).let { state ->
            val (claimedState, claimed) = planner.claimDue(planner.reconcile(state, at(21, 21, 30)).state, at(21, 21, 30))
            assertEquals(listOf("evening"), claimed.due.map { it.cueName })
            planner.reportDelivery(claimedState, claimed.due, claimed.due.map { it.id }.toSet(), null, at(21, 21, 30)).first
        }
        assertEquals(listOf("heating", "lights"), started.jobs.map { it.cueName })

        val alarm = started.alarm(1)!!
        listOf(planner.resumeAll(started, now), planner.setEnabled(started, 1, true, now), planner.save(started, alarm, now)).forEach {
            assertEquals(started.occurrences, it.occurrences)
            assertEquals(started.jobs, it.jobs)
        }

        val edited = planner.save(started, alarm.copy(label = "Office"), now)
        assertFalse(edited.occurrence(1)!!.cuesEnabled)
        assertTrue(edited.jobs.isEmpty())
    }

    @Test
    fun `the pause of every alarm ends once each was resumed on its own`() {
        val now = at(20, 22)
        val resumeOn = LocalDate.of(2026, 12, 23)
        val paused = planner.pauseAll(saved(now = now), resumeOn, now)
        val resumed = planner.reconcile(planner.setEnabled(paused, 1, enabled = true, now), now).state
        assertNull(planner.pause(resumed, 1, resumeOn, now).pausedUntil(LocalDate.of(2026, 12, 20)))
    }

    @Test
    fun `pause is cleared once its resume date has come`() {
        val paused = planner.pause(saved(now = at(20, 22)), 1, LocalDate.of(2026, 12, 23), at(20, 22))
        assertEquals(LocalDate.of(2026, 12, 23), paused.occurrence(1)!!.date)
        val result = planner.reconcile(paused, at(23, 7, 30)).state
        assertNull(result.activation(1)!!.resumeOn)
    }

    @Test
    fun `disabling removes the next occurrence and stops a snooze`() {
        val snoozed = planner.snooze(planner.reconcile(saved(now = at(20, 22)), at(21, 7, 30)).state, 1, at(21, 7, 31))
        val disabled = planner.setEnabled(snoozed, 1, false, at(21, 7, 35))
        assertNull(disabled.occurrence(1))
        assertTrue(disabled.rings.isEmpty())
        assertTrue(disabled.jobs.none { it.occurrenceAlarmTime > at(21, 7, 35) })
    }

    @Test
    fun `making an alarm silent stops its snooze`() {
        val snoozed = planner.snooze(planner.reconcile(saved(now = at(20, 22)), at(21, 7, 30)).state, 1, at(21, 7, 31))
        val silent = planner.save(snoozed, work.copy(silent = true, cues = listOf(prepare)), at(21, 7, 35))
        assertTrue(silent.rings.isEmpty())
    }

    private val checked = work.copy(wakeUpCheckMinutes = 10)

    /** Dismissed at 7:31, hence asked at 7:41 and rung again at 7:43. */
    private fun dismissed(alarm: Alarm = checked) =
        planner.dismiss(planner.reconcile(saved(alarm, at(20, 22)), at(21, 7, 30)).state, 1, at(21, 7, 31))

    @Test
    fun `an alarm rings again when the user does not confirm that they are up, until they do`() {
        val waiting = dismissed()
        assertFalse(planner.reconcile(waiting, at(21, 7, 40)).state.wakeUpCheck!!.asked)
        val asked = planner.reconcile(waiting, at(21, 7, 41)).state
        assertTrue(asked.wakeUpCheck!!.asked)
        assertTrue(asked.rings.isEmpty())

        val again = planner.reconcile(asked, at(21, 7, 43))
        assertEquals(RingState.RINGING, again.state.ring(1)!!.state)
        assertNull(again.state.wakeUpCheck)
        assertEquals(listOf(CheckedWakeUp("Work", Outcome.NOT_UP)), again.checked)

        val dismissedAgain = planner.dismiss(again.state, 1, at(21, 7, 44))
        assertEquals(at(21, 7, 54), dismissedAgain.wakeUpCheck!!.askAt)
        val confirmed = planner.confirmUp(dismissedAgain)
        assertEquals(listOf(CheckedWakeUp("Work", Outcome.UP)), confirmed.checked)
        assertTrue(planner.reconcile(confirmed.state, at(21, 7, 56)).state.rings.isEmpty())
    }

    @Test
    fun `Home Assistant confirms that the user is up from the moment the alarm began to ring`() {
        val ringing = planner.reconcile(saved(checked, at(20, 22)), at(21, 7, 30)).state
        val snoozed = planner.reconcile(planner.snooze(ringing, 1, at(21, 7, 31)), at(21, 7, 41)).state
        val waiting = planner.dismiss(snoozed, 1, at(21, 7, 42))
        assertEquals(waiting, planner.confirmUpFromHomeAssistant(waiting, at(21, 7, 29)).state)
        val confirmed = planner.confirmUpFromHomeAssistant(waiting, at(21, 7, 30))
        assertNull(confirmed.state.wakeUpCheck)
        assertEquals(listOf(CheckedWakeUp("Work", Outcome.UP_IN_HOME_ASSISTANT)), confirmed.checked)

        // Once it rang again, what came before no longer counts.
        val again = planner.dismiss(planner.reconcile(waiting, at(21, 7, 54)).state, 1, at(21, 7, 55))
        assertEquals(again, planner.confirmUpFromHomeAssistant(again, at(21, 7, 53)).state)
        assertNull(planner.confirmUpFromHomeAssistant(again, at(21, 7, 54)).state.wakeUpCheck)
    }

    @Test
    fun `Home Assistant neither stops a ringing nor a snooze`() {
        val ringing = planner.reconcile(saved(checked, at(20, 22)), at(21, 7, 30)).state
        val snoozed = planner.snooze(ringing, 1, at(21, 7, 31))
        listOf(ringing, snoozed).forEach { assertEquals(Transition(it), planner.confirmUpFromHomeAssistant(it, at(21, 7, 32))) }
    }

    @Test
    fun `dismissal cues are sent once, however many times the alarm rings again`() {
        val again = planner.reconcile(dismissed(), at(21, 7, 43)).state
        val dismissedAgain = planner.dismiss(again, 1, at(21, 7, 44))
        assertEquals(listOf(at(21, 7, 41)), dismissedAgain.jobs.filter { it.cueName == "coffee" }.map { it.fireAt })
    }

    @Test
    fun `an alarm that rings out, or is dismissed early, is not followed by a wake-up check`() {
        val ringing = planner.reconcile(saved(checked, at(20, 22)), at(21, 7, 30)).state
        assertNull(planner.reconcile(ringing, at(21, 7, 40)).state.wakeUpCheck)
        assertNull(planner.dismissEarly(saved(checked, at(20, 22)), 1, at(21, 7, 10)).wakeUpCheck)
    }

    @Test
    fun `a one-time alarm rings again although it is turned off`() {
        val waiting = dismissed(checked.copy(days = emptySet()))
        assertNull(waiting.activation(1))
        assertEquals(RingState.RINGING, planner.reconcile(waiting, at(21, 7, 43)).state.ring(1)!!.state)
    }

    @Test
    fun `a dismissal replaces the wake-up check of an earlier alarm, unless it has none of its own`() {
        fun afterSecond(second: Alarm): SchedulerState {
            val ringing = planner.reconcile(planner.save(dismissed(), second, at(21, 7, 32)), at(21, 7, 35)).state
            return planner.dismiss(ringing, 2, at(21, 7, 36))
        }
        val second = Alarm(2, 7, 35, wakeUpCheckMinutes = 15)
        assertEquals(2L to at(21, 7, 51), afterSecond(second).wakeUpCheck!!.let { it.alarmId to it.askAt })
        assertEquals(1L to at(21, 7, 41), afterSecond(second.copy(wakeUpCheckMinutes = 0)).wakeUpCheck!!.let { it.alarmId to it.askAt })
        assertEquals(at(21, 7, 45), planner.confirmUp(planner.save(dismissed(), second.copy(minute = 45), at(21, 7, 36))).state.occurrence(2)!!.alarmTime)
    }

    @Test
    fun `turning off, silencing or deleting an alarm ends its wake-up check, but not editing it`() {
        val now = at(21, 7, 35)
        assertNull(planner.setEnabled(dismissed(), 1, false, now).wakeUpCheck)
        assertNull(planner.save(dismissed(), checked.copy(silent = true, cues = emptyList()), now).wakeUpCheck)
        assertNull(planner.delete(dismissed(), 1).wakeUpCheck)
        assertEquals(dismissed().wakeUpCheck, planner.save(dismissed(), checked.copy(label = "Office", wakeUpCheckMinutes = 0), now).wakeUpCheck)
    }

    @Test
    fun `a wake-up check the phone was off for rings late, or is missed`() {
        assertEquals(RingState.RINGING, planner.reconcile(dismissed(), at(21, 7, 50)).state.ring(1)!!.state)
        val late = planner.reconcile(dismissed(), at(21, 9))
        assertTrue(late.state.rings.isEmpty())
        assertEquals(listOf(Missed(1, "Work")), late.missed)
    }

    @Test
    fun `an alarm edited to ring during its wake-up check keeps its own ringing`() {
        val edited = planner.save(dismissed(), checked.copy(minute = 42, cues = listOf(coffee)), at(21, 7, 35))
        val state = planner.reconcile(planner.reconcile(edited, at(21, 7, 42)).state, at(21, 7, 43)).state
        assertEquals(at(21, 7, 42) to true, state.ring(1)!!.let { it.at to it.cuesEnabled })
        assertNull(state.wakeUpCheck)
    }

    @Test
    fun `alarms that ring together are snoozed and dismissed together, each with its cues`() {
        val other = Alarm(2, 7, 30, label = "Other", days = setOf(1), snoozeMinutes = 5, cues = listOf(Cue(1, "music", Anchor.DISMISSAL, 0)))
        val state = planner.save(saved(now = at(20, 22)), other, at(20, 22))
        val transition = planner.reconcile(state, at(21, 7, 30))
        assertTrue(transition.missed.isEmpty())
        assertEquals(2L, transition.state.ringing!!.alarmId)

        val snoozed = planner.snooze(transition.state, 2, at(21, 7, 31))
        assertEquals(listOf(at(21, 7, 36), at(21, 7, 36)), snoozed.rings.map { it.at })
        val again = planner.reconcile(snoozed, at(21, 7, 36)).state
        assertEquals(2L, again.ringing!!.alarmId)

        val dismissed = planner.dismiss(again, 2, at(21, 7, 37))
        assertTrue(dismissed.rings.isEmpty())
        assertEquals(at(21, 7, 47), dismissed.jobs.single { it.cueName == "coffee" }.fireAt)
        assertEquals(at(21, 7, 37), dismissed.jobs.single { it.cueName == "music" }.fireAt)
    }

    @Test
    fun `a snooze that ends while another alarm rings rings with it`() {
        val backup = Alarm(2, 7, 40, label = "Backup", days = setOf(1), cues = listOf(Cue(1, "music", Anchor.DISMISSAL, 0)))
        val state = planner.save(saved(now = at(20, 22)), backup, at(20, 22))
        val snoozed = planner.snooze(planner.reconcile(state, at(21, 7, 30)).state, 1, at(21, 7, 30))
        val both = planner.reconcile(snoozed, at(21, 7, 40))
        assertTrue(both.missed.isEmpty())
        val dismissed = planner.dismiss(both.state, both.state.ringing!!.alarmId, at(21, 7, 41))
        assertTrue(dismissed.rings.isEmpty())
        assertTrue(dismissed.jobs.map { it.cueName }.containsAll(listOf("coffee", "music")))
    }

    @Test
    fun `dismissing a snoozed alarm leaves the one ringing`() {
        val backup = Alarm(2, 7, 35, label = "Backup", days = setOf(1))
        val state = planner.save(saved(now = at(20, 22)), backup, at(20, 22))
        val snoozed = planner.snooze(planner.reconcile(state, at(21, 7, 30)).state, 1, at(21, 7, 30))
        val ringing = planner.reconcile(snoozed, at(21, 7, 35)).state
        assertEquals(listOf(2L), planner.dismiss(ringing, 1, at(21, 7, 36)).rings.map { it.alarmId })
        assertEquals(listOf(1L), planner.dismiss(ringing, 2, at(21, 7, 36)).rings.map { it.alarmId })
    }

    @Test
    fun `an alarm under another one is missed with it, or rings again if it has time left`() {
        val short = Alarm(2, 7, 35, label = "Short", days = setOf(1), ringMinutes = 1)
        val long = short.copy(label = "Long", ringMinutes = 20)
        fun ringing(other: Alarm) = planner.reconcile(planner.reconcile(planner.save(saved(now = at(20, 22)), other, at(20, 22)), at(21, 7, 30)).state, at(21, 7, 35)).state

        val leftAlone = planner.reconcile(ringing(short), at(21, 7, 36))
        assertEquals(listOf(Missed(2, "Short")), leftAlone.missed)
        assertEquals(1L, leftAlone.state.ringing!!.alarmId)

        val underLong = planner.reconcile(ringing(long), at(21, 7, 50))
        assertTrue(underLong.missed.isEmpty())
        val ended = planner.reconcile(underLong.state, at(21, 7, 55))
        assertEquals(listOf(Missed(1, "Work"), Missed(2, "Long")), ended.missed)
        assertTrue(ended.state.rings.isEmpty())
    }

    @Test
    fun `an alarm rings for its whole length once faded in`() {
        val ringing = planner.reconcile(saved(work.copy(fadeInSeconds = 300, ringMinutes = 1), at(20, 22)), at(21, 7, 30)).state
        assertEquals(1L, planner.reconcile(ringing, at(21, 7, 35)).state.ringing!!.alarmId)
        assertNull(planner.reconcile(ringing, at(21, 7, 36)).state.ringing)
    }

    @Test
    fun `setting the clock back while an alarm rings does not make it ring for longer`() {
        val ringing = planner.reconcile(saved(now = at(20, 22)), at(21, 7, 30)).state
        assertEquals(ringing.rings, planner.reconcile(ringing, at(21, 7, 30) - 30_000).state.rings)
        val setBack = planner.reconcile(ringing, at(21, 6)).state
        assertEquals(1L, setBack.ringing!!.alarmId)
        assertNull(planner.reconcile(setBack, at(21, 6, 10)).state.ringing)
    }

    @Test
    fun `an alarm the phone was off for is missed rather than dismissed with a later one`() {
        val later = Alarm(2, 9, 0, label = "Later", days = setOf(1))
        val state = planner.reconcile(planner.save(saved(now = at(20, 22)), later, at(20, 22)), at(21, 7, 30)).state
        val rebooted = planner.reconcile(state, at(21, 9))
        assertEquals(listOf(Missed(1, "Work")), rebooted.missed)
        assertEquals(listOf(2L), rebooted.state.rings.map { it.alarmId })
    }

    @Test
    fun `cancelling alarms that ring together skips none of their next occurrences`() {
        val other = Alarm(2, 7, 30, label = "Other", days = setOf(1, 2))
        val ringing = planner.reconcile(planner.save(saved(now = at(20, 22)), other, at(20, 22)), at(21, 7, 30)).state
        val cancelled = planner.cancelNext(ringing, listOf(1, 2), at(21, 7, 31))
        assertTrue(cancelled.rings.isEmpty())
        assertEquals(listOf(LocalDate.of(2026, 12, 22), LocalDate.of(2026, 12, 22)), cancelled.occurrences.map { it.date })
    }

    @Test
    fun `reconcile rings an occurrence that came during a short reboot and misses an old one`() {
        val state = saved(now = at(20, 22))
        val late = planner.reconcile(state, at(21, 7, 35)).state
        assertEquals(RingState.RINGING, late.ring(1)!!.state)

        val tooLate = planner.reconcile(state, at(21, 9))
        assertTrue(tooLate.state.rings.isEmpty())
        assertEquals(listOf(Missed(1, "Work")), tooLate.missed)
        assertEquals(LocalDate.of(2026, 12, 22), tooLate.state.occurrence(1)!!.date)
    }

    @Test
    fun `an alarm time follows the time zone`() {
        val state = saved(now = at(20, 22))
        // Off during a flight, the phone starts in New York where 07:30 is still to come.
        val abroad = Planner(ZoneId.of("America/New_York")) { "job-${++ids}" }
        val landed = abroad.reconcile(state, at(21, 9))
        assertTrue(landed.missed.isEmpty())
        assertEquals(at(21, 13, 30), landed.state.occurrence(1)!!.alarmTime)
        assertEquals(listOf(at(21, 13), at(21, 14, 30)), landed.state.jobs.map { it.fireAt }.sorted())
    }

    @Test
    fun `setting the clock back plans the occurrences that are to come again`() {
        val ahead = planner.reconcile(saved(now = at(21, 20)), at(23, 20)).state
        assertEquals(LocalDate.of(2026, 12, 24), ahead.occurrence(1)!!.date)

        val back = planner.reconcile(ahead, at(21, 20)).state
        assertEquals(LocalDate.of(2026, 12, 22), back.occurrence(1)!!.date)
        assertEquals(listOf(at(22, 7), at(22, 8, 30)), back.jobs.map { it.fireAt }.sorted())
        assertEquals(back, planner.reconcile(back, at(21, 20, 5)).state)
    }

    @Test
    fun `a clock correction does not ring an alarm again`() {
        val ringing = planner.reconcile(saved(now = at(20, 22)), at(21, 7, 30) + 10_000).state
        val dismissed = planner.dismiss(ringing, 1, at(21, 7, 30) + 20_000)
        assertEquals(dismissed, planner.reconcile(dismissed, at(21, 7, 30) - 20_000).state)
    }

    @Test
    fun `setting the clock back keeps an occurrence that is still the next one`() {
        val state = saved(now = at(20, 22))
        assertEquals(state, planner.reconcile(state, at(20, 12)).state)
    }

    @Test
    fun `delivery retries until the retry window ends, then drops the cue`() {
        val state = saved(work.copy(cues = listOf(prepare)), at(20, 22))
        val job = state.jobs.single()
        assertTrue(planner.claimDue(state, at(21, 6, 59)).second.due.isEmpty())

        val (claimedState, claimed) = planner.claimDue(state, at(21, 7))
        assertEquals(listOf(job), claimed.due)
        assertEquals(at(21, 7) + Planner.CLAIM_LEASE, claimedState.jobs.single().nextAttemptAt)
        assertTrue(planner.claimDue(claimedState, at(21, 7, 1)).second.due.isEmpty())
        val failed = planner.reportDelivery(claimedState, claimed.due, emptySet(), SendFailure.UNREACHABLE, at(21, 7)).first.jobs.single()
        assertEquals(1, failed.attempts)
        assertEquals(at(21, 7) + 15_000, failed.nextAttemptAt)

        val late = state.copy(jobs = listOf(failed))
        val dropped = planner.reportDelivery(late, listOf(failed), emptySet(), SendFailure.CREDENTIALS, job.deadline)
        assertTrue(dropped.first.jobs.isEmpty())
        assertEquals(SendFailure.CREDENTIALS, dropped.second.dropped.single().failure)

        val expired = planner.claimDue(late, job.deadline + 1)
        assertTrue(expired.second.due.isEmpty())
        assertTrue(expired.first.jobs.isEmpty())
        assertEquals(SendFailure.UNREACHABLE, expired.second.expired.single().failure)
    }

    @Test
    fun `published cues leave the queue`() {
        val state = saved(work.copy(cues = listOf(prepare)), at(20, 22))
        val result = planner.reportDelivery(state, state.jobs, setOf(state.jobs.single().id), null, at(21, 7))
        assertTrue(result.first.jobs.isEmpty())
        assertEquals(state.jobs, result.second.published)
    }

    @Test
    fun `a cue replanned away while publishing still counts as published`() {
        val state = saved(work.copy(cues = listOf(prepare)), at(20, 22))
        val (claimedState, claimed) = planner.claimDue(state, at(21, 7))
        val replanned = claimedState.copy(jobs = emptyList())
        val result = planner.reportDelivery(replanned, claimed.due, setOf(claimed.due.single().id), null, at(21, 7))
        assertEquals(claimed.due, result.second.published)
    }

    @Test
    fun `retry delay grows to a minute`() {
        assertEquals(listOf(15_000L, 30_000L, 60_000L, 60_000L), (1..4).map(Planner::retryDelay))
    }

    @Test
    fun `alarm time in a daylight saving gap moves forward`() {
        val night = Alarm(1, 2, 30, days = setOf(7))
        val state = saved(night, LocalDateTime.of(2027, 3, 27, 12, 0).atZone(zone).toInstant().toEpochMilli())
        assertEquals(LocalDateTime.of(2027, 3, 28, 3, 30).atZone(zone).toInstant().toEpochMilli(), state.occurrence(1)!!.alarmTime)
    }

    @Test
    fun `next rings for the earliest alarm that is not silent, or when a snooze ends`() {
        val night = Alarm(2, 6, 0, silent = true)
        val gym = Alarm(3, 9, 0)
        val state = planner.save(planner.save(saved(now = at(20, 22)), night, at(20, 22)), gym, at(20, 22))
        assertEquals(at(21, 7, 30), state.nextRingAt)
        assertNull(state.ringsAt(2))

        val ringing = planner.reconcile(state, at(21, 7, 30)).state
        assertEquals(at(21, 9), ringing.nextRingAt)
        assertEquals(at(21, 7, 40), planner.snooze(ringing, 1, at(21, 7, 30)).nextRingAt)
        assertNull(SchedulerState().nextRingAt)
    }

    private fun request(state: SchedulerState, now: Long, days: Set<Int> = emptySet(), label: String = "", hour: Int = 7) =
        planner.request(state, LocalTime.of(hour, 30), days, label, now)

    @Test
    fun `a requested alarm rings once, or on the days asked for`() {
        val (once, id) = request(saved(now = at(20, 22)), at(20, 22), label = "Train", hour = 6)
        assertEquals("Train", once.alarm(id)!!.label)
        assertEquals(at(21, 6, 30), once.occurrence(id)!!.alarmTime)
        assertEquals(id, once.lastId)
        assertEquals(2, once.alarms.size)

        val (weekend, other) = request(once, at(20, 22), days = setOf(6, 7))
        assertEquals(at(26, 7, 30), weekend.occurrence(other)!!.alarmTime)
    }

    @Test
    fun `an alarm that already rings when asked is left as it is, even once its cues began`() {
        val state = saved(now = at(20, 22))
        assertEquals(state to 1L, request(state, at(21, 7, 10)))
        assertEquals(state to 1L, request(state, at(21, 7, 10), days = work.days, label = "work"))
        assertEquals(2, request(state, at(21, 7, 10), label = "Train").first.alarms.size)
        // On Friday evening, the alarm next rings on Monday, not on Saturday.
        assertEquals(2, request(saved(now = at(25, 22)), at(25, 22)).first.alarms.size)
    }

    @Test
    fun `an alarm turned off, paused or dismissed early rings again with its cues when asked`() {
        val now = at(20, 22)
        val off = planner.setEnabled(saved(now = now), 1, false, now)
        val paused = planner.pause(saved(now = now), 1, LocalDate.of(2026, 12, 23), now)
        listOf(off, paused).forEach {
            val (state, id) = request(it, now, days = work.days)
            assertEquals(1L, id)
            assertEquals(at(21, 7, 30), state.occurrence(1)!!.alarmTime)
            assertEquals(2, state.jobs.size)
        }

        val early = planner.dismissEarly(saved(now = now), 1, at(21, 6, 45))
        assertEquals(at(21, 7, 30), request(early, at(21, 6, 50), days = work.days).first.occurrence(1)!!.alarmTime)
    }

    @Test
    fun `finds the alarms still to ring by time, label or order`() {
        val now = at(20, 22)
        val train = Alarm(2, 19, 0, label = "Train")
        val off = Alarm(3, 7, 30, label = "Old work")
        val night = Alarm(4, 5, 0, silent = true)
        val on = listOf(work, train, off, night).fold(SchedulerState(lastId = 4)) { current, alarm -> planner.save(current, alarm, now) }
        val state = planner.setEnabled(on, 3, false, now)
        fun find(search: AlarmSearch, from: SchedulerState = state) = planner.find(from, search).map { it.id }

        assertEquals(listOf(1L, 2L), find(AlarmSearch.Any))
        assertEquals(listOf(1L), find(AlarmSearch.Next))
        assertEquals(listOf(1L), find(AlarmSearch.At(LocalTime.of(7, 30))))
        assertEquals(listOf(2L), find(AlarmSearch.Labelled("train")))
        assertEquals(listOf(1L), find(AlarmSearch.Next, planner.reconcile(state, at(21, 7, 30)).state))
        assertEquals(listOf(2L), find(AlarmSearch.Next, planner.cancelNext(planner.cancelNext(state, listOf(1), now), listOf(1), at(21, 7))))
    }

    @Test
    fun `cancelling turns off an alarm that rings once, and skips one more occurrence of the others`() {
        val now = at(20, 22)
        val once = saved(work.copy(days = emptySet()), now)
        assertNull(planner.cancelNext(once, listOf(1), now).activation(1))

        val skipped = planner.cancelNext(saved(now = now), listOf(1), now)
        assertEquals(LocalDate.of(2026, 12, 22), skipped.occurrence(1)!!.date)
        assertEquals(LocalDate.of(2026, 12, 23), planner.cancelNext(skipped, listOf(1), now).occurrence(1)!!.date)

        val ringing = planner.reconcile(saved(now = now), at(21, 7, 30)).state
        val dismissed = planner.cancelNext(ringing, listOf(1), at(21, 7, 31))
        assertNull(dismissed.ring(1))
        assertEquals(LocalDate.of(2026, 12, 22), dismissed.occurrence(1)!!.date)
    }

    @Test
    fun `a silent alarm does not answer a request to ring`() {
        val state = saved(work.copy(silent = true), at(20, 22))
        assertEquals(2, request(state, at(20, 22), days = work.days).first.alarms.size)
    }

    @Test
    fun `importing replaces every alarm and turns off the ones that rang once meanwhile`() {
        val before = planner.reconcile(saved(now = at(20, 22)), at(21, 7, 30)).state
        val alarms = listOf(work, Alarm(2, 9, 0), Alarm(3, 21, 0), Alarm(4, 6, 0))
        val imported = AlarmSet(alarms, listOf(1L, 2L, 3L).map { Activation(it) }, resumeOn = null)
        val state = planner.replaceAll(before.copy(lastId = 5), imported, exportedAt = at(20, 8), now = at(21, 7, 35))

        assertEquals(listOf(6L, 7L, 8L, 9L), state.alarms.map { it.id })
        assertEquals(listOf(6L), state.activations.map { it.alarmId })
        assertEquals(LocalDate.of(2026, 12, 22), state.occurrence(6)!!.date)
        assertEquals(listOf(6L), state.occurrences.map { it.alarmId })
        assertTrue(state.rings.isEmpty())
        assertTrue(state.jobs.isNotEmpty() && state.jobs.all { it.alarmId == 6L })
        assertEquals(9L, state.lastId)
    }

    @Test
    fun `importing keeps an alarm that rings once and is still to come`() {
        val state = planner.replaceAll(SchedulerState(), AlarmSet(listOf(Alarm(2, 9, 0)), listOf(Activation(2)), resumeOn = null), exportedAt = at(21, 7), now = at(21, 8))
        assertEquals(at(21, 9), state.occurrence(1)!!.alarmTime)
    }

    @Test
    fun `importing keeps the pause of every alarm, which can be ended at once`() {
        val now = at(20, 22)
        val resumeOn = LocalDate.of(2026, 12, 23)
        val exported = planner.pauseAll(saved(now = now), resumeOn, now)
        val imported = AlarmSet(exported.alarms, exported.activations, exported.resumeOn)
        val state = planner.reconcile(planner.replaceAll(SchedulerState(lastId = 5), imported, exportedAt = now, now = now), now).state
        assertEquals(resumeOn, state.pausedUntil(LocalDate.of(2026, 12, 21)))
        assertEquals(resumeOn, state.occurrence(6)!!.date)
        assertEquals(LocalDate.of(2026, 12, 21), planner.resumeAll(state, now).occurrence(6)!!.date)
    }

    @Test
    fun `saving settings opened before an occurrence was cancelled does not bring it back`() {
        val now = at(20, 22)
        val cancelled = planner.cancelNext(saved(now = now), listOf(1), now)
        val edited = planner.save(cancelled, work.copy(label = "Office"), now)
        assertEquals(LocalDate.of(2026, 12, 22), edited.occurrence(1)!!.date)
        assertEquals("Office", edited.alarm(1)!!.label)

        assertEquals(LocalDate.of(2026, 12, 21), planner.save(cancelled, AlarmEdit(work, Pause(resumeOn = null)), now).occurrence(1)!!.date)
        assertEquals(LocalDate.of(2026, 12, 24), planner.save(cancelled, AlarmEdit(work, Pause(LocalDate.of(2026, 12, 24))), now).occurrence(1)!!.date)
    }

    @Test
    fun `an alarm that no longer repeats is not paused`() {
        val now = at(20, 22)
        val paused = planner.pause(saved(now = now), 1, LocalDate.of(2026, 12, 28), now)
        val once = planner.save(paused, work.copy(days = emptySet()), now)
        assertEquals(LocalDate.of(2026, 12, 21), once.occurrence(1)!!.date)
        assertNull(once.activation(1)!!.resumeOn)
    }

    private fun day(day: Int) = LocalDate.of(2026, 12, day)

    /** The work alarm, whose occurrence of [day] is at another time. */
    private fun changed(day: Int, hour: Int, minute: Int = 0, now: Long = at(20, 22)) =
        planner.save(saved(now = at(20, 22)), AlarmEdit(work, changedTimes = listOf(ChangedTime(day(day), LocalTime.of(hour, minute)))), now)

    private fun SchedulerState.at(now: Long) = planner.reconcile(this, now).state

    @Test
    fun `a changed time moves the next occurrence with its cues, and only that one`() {
        val state = changed(21, 7)
        assertEquals(at(21, 7), state.occurrence(1)!!.alarmTime)
        assertEquals(setOf(at(21, 6, 30), at(21, 8)), state.jobs.map { it.fireAt }.toSet())

        val ringing = state.at(at(21, 7))
        assertEquals(RingState.RINGING, ringing.ring(1)!!.state)
        assertEquals(at(22, 7, 30), ringing.occurrence(1)!!.alarmTime)
        assertEquals(at(22, 7, 30), planner.dismiss(ringing, 1, at(21, 7, 1)).at(at(21, 7, 30)).occurrence(1)!!.alarmTime)
        assertTrue(ringing.at(at(22, 7, 30)).activation(1)!!.changedTimes.isEmpty())

        val later = changed(21, 9)
        assertTrue(later.at(at(21, 7, 30)).rings.isEmpty())
        assertEquals(RingState.RINGING, later.at(at(21, 9)).ring(1)!!.state)
    }

    @Test
    fun `an occurrence over at a changed time does not come back at the usual one`() {
        val dismissed = planner.dismissEarly(changed(21, 7), 1, at(21, 6, 40))
        val rung = planner.dismiss(changed(21, 7).at(at(21, 7)), 1, at(21, 7, 1))
        listOf(dismissed, rung).forEach { state ->
            val now = at(21, 7, 10)
            assertEquals(at(22, 7, 30), planner.save(state, work.copy(label = "Office"), now).occurrence(1)!!.alarmTime)
            val times = state.activation(1)!!.changedTimes + ChangedTime(day(22), LocalTime.of(6, 0))
            assertEquals(at(22, 6), planner.save(state, AlarmEdit(work, changedTimes = times), now).occurrence(1)!!.alarmTime)
            // As for an occurrence dismissed early.
            assertEquals(at(21, 7, 30), planner.setEnabled(state, 1, true, now).occurrence(1)!!.alarmTime)
        }
    }

    @Test
    fun `a changed time does not outlive the occurrence it was chosen for`() {
        val state = changed(21, 7)
        assertEquals(at(22, 7, 30), planner.cancelNext(state, listOf(1), at(20, 22)).occurrence(1)!!.alarmTime)
        assertEquals(at(21, 7, 30), planner.save(state, AlarmEdit(work, changedTimes = emptyList()), at(20, 22)).occurrence(1)!!.alarmTime)

        val off = planner.setEnabled(state, 1, false, at(20, 22))
        assertEquals(at(21, 7, 30), planner.setEnabled(off, 1, true, at(20, 22)).occurrence(1)!!.alarmTime)

        // Chosen for the first occurrence after a pause that is then ended.
        val paused = planner.save(state, AlarmEdit(work, Pause(day(23)), listOf(ChangedTime(day(23), LocalTime.of(6, 0)))), at(20, 22))
        assertEquals(at(23, 6), paused.occurrence(1)!!.alarmTime)
        val resumed = planner.pause(paused, 1, null, at(20, 22))
        assertEquals(at(21, 7, 30), resumed.occurrence(1)!!.alarmTime)
        assertTrue(resumed.activation(1)!!.changedTimes.isEmpty())
    }

    @Test
    fun `a changed time follows the time zone and setting the clock back`() {
        val state = changed(21, 7)
        val abroad = Planner(ZoneId.of("America/New_York")).reconcile(state, at(21, 1)).state
        assertEquals(at(21, 13), abroad.occurrence(1)!!.alarmTime)
        assertEquals(at(21, 7), state.at(at(21, 7)).at(at(21, 5)).occurrence(1)!!.alarmTime)
    }

    @Test
    fun `finds and requests an alarm by the time it next rings at`() {
        val state = changed(21, 7)
        assertEquals(listOf(1L), planner.find(state, AlarmSearch.At(LocalTime.of(7, 0))).map { it.id })
        assertTrue(planner.find(state, AlarmSearch.At(LocalTime.of(7, 30))).isEmpty())
        assertEquals(state to 1L, planner.request(state, LocalTime.of(7, 0), emptySet(), "", at(20, 22)))
    }

    private val flight = Alarm(2, 4, 45, label = "Flight", date = LocalDate.of(2026, 12, 31))

    @Test
    fun `an alarm that rings once waits for its date, then turns itself off`() {
        val state = saved(flight, at(21, 22))
        assertEquals(at(31, 4, 45), state.occurrence(2)!!.alarmTime)
        assertEquals(state, planner.pauseAll(state, day(31), at(21, 22)).copy(resumeOn = null))

        val offAndOn = planner.setEnabled(planner.setEnabled(state, 2, false, at(21, 22)), 2, true, at(21, 22))
        assertEquals(at(31, 4, 45), offAndOn.occurrence(2)!!.alarmTime)

        val rung = planner.dismiss(state.at(at(31, 4, 45)), 2, at(31, 4, 46))
        assertNull(rung.activation(2))
        assertEquals(LocalDate.of(2027, 1, 1), planner.setEnabled(rung, 2, true, at(31, 5)).occurrence(2)!!.date)
    }

    @Test
    fun `a date is ignored once its alarm time is past, and by an alarm that repeats`() {
        assertEquals(LocalDate.of(2027, 1, 1), saved(flight, at(31, 5)).occurrence(2)!!.date)
        assertEquals(at(22, 4, 45), saved(flight.copy(days = setOf(2)), at(21, 22)).occurrence(2)!!.alarmTime)
    }

    @Test
    fun `a requested alarm does not wait for the date of another one`() {
        val off = planner.setEnabled(saved(flight, at(21, 22)), 2, false, at(21, 22))
        listOf(saved(flight, at(21, 22)), off).forEach { state ->
            val (requested, id) = planner.request(state, flight.time, emptySet(), "", at(21, 22))
            assertEquals(3L, id)
            assertEquals(at(22, 4, 45), requested.occurrence(3)!!.alarmTime)
        }
        assertEquals(2L, planner.request(saved(flight, at(21, 22)), flight.time, emptySet(), "", at(30, 22)).second)
    }
}
