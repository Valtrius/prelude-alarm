package com.preludealarm.android.schedule

import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.EarlyRing
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.schedule.DismissedStep.CueSent
import com.preludealarm.android.schedule.DismissedStep.Dismissal
import com.preludealarm.android.schedule.DismissedStep.Ringing
import com.preludealarm.android.schedule.Planner.Companion.MINUTE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class EarlyDismissalTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val planner = Planner(zone)

    // 2026-12-21 is a Monday.
    private val alarmTime = LocalDateTime.of(2026, 12, 21, 6, 30).atZone(zone).toInstant().toEpochMilli()
    private val now = alarmTime - 20 * MINUTE
    private val alarm = Alarm(
        1, 6, 30, days = setOf(1, 2),
        cues = listOf(
            Cue(1, "lights", Anchor.ALARM_TIME, 0),
            Cue(2, "heating", Anchor.ALARM_TIME, -45),
            Cue(3, "shutters", Anchor.ALARM_TIME, -15),
            Cue(4, "coffee", Anchor.DISMISSAL, 0),
            Cue(5, "radio", Anchor.DISMISSAL, 10),
        ),
    )

    private fun steps(alarm: Alarm, savedAt: Long) = planner.earlyDismissal(planner.save(SchedulerState(), alarm, savedAt), 1, now)!!.steps

    @Test
    fun `follows the clock, with dismissal cues counted from now`() {
        assertEquals(
            listOf(
                CueSent("heating", alarmTime - 45 * MINUTE, past = true),
                Dismissal(now),
                CueSent("coffee", now),
                CueSent("shutters", alarmTime - 15 * MINUTE),
                CueSent("radio", now + 10 * MINUTE),
                CueSent("lights", alarmTime),
                Ringing(alarmTime),
            ),
            steps(alarm, savedAt = alarmTime - 600 * MINUTE),
        )
    }

    @Test
    fun `shows the early rings that rang since the alarm was set, and those prevented`() {
        val early = alarm.copy(cues = emptyList(), earlyRings = listOf(EarlyRing(1, 10), EarlyRing(2, 30), EarlyRing(3, 50)))
        assertEquals(
            listOf(
                DismissedStep.EarlyRing(alarmTime - 30 * MINUTE, past = true),
                Dismissal(now),
                DismissedStep.EarlyRing(alarmTime - 10 * MINUTE),
                Ringing(alarmTime),
            ),
            steps(early, savedAt = alarmTime - 40 * MINUTE),
        )
    }

    @Test
    fun `shows no cue when the occurrence sends none`() {
        assertEquals(listOf(Dismissal(now), Ringing(alarmTime)), steps(alarm, savedAt = alarmTime - 30 * MINUTE))
    }

    @Test
    fun `tells when the alarm rings next, and nothing once it is too late to dismiss it early`() {
        val state = planner.save(SchedulerState(), alarm, alarmTime - 600 * MINUTE)
        assertEquals(LocalDate.of(2026, 12, 22), planner.earlyDismissal(state, 1, now)!!.next)
        assertNull(planner.earlyDismissal(state, 1, alarmTime))
    }
}
