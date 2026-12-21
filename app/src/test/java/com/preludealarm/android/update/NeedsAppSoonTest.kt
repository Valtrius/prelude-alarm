package com.preludealarm.android.update

import com.preludealarm.android.model.CueJob
import com.preludealarm.android.model.Occurrence
import com.preludealarm.android.model.Ring
import com.preludealarm.android.model.RingState
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.schedule.Planner.Companion.MINUTE
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NeedsAppSoonTest {
    private val now = 1_000 * MINUTE

    private fun occurrenceAt(time: Long) = SchedulerState(occurrences = listOf(Occurrence(1, LocalDate.of(2026, 12, 21), time, true)))
    private fun cueAt(time: Long) = SchedulerState(jobs = listOf(CueJob("a", 1, time, "Work", "heating", time, time + 15 * MINUTE)))

    @Test
    fun `an alarm or a cue due within minutes needs the app`() {
        assertTrue(occurrenceAt(now + 2 * MINUTE).needsAppWithin(5 * MINUTE, now))
        assertTrue(cueAt(now + 2 * MINUTE).needsAppWithin(5 * MINUTE, now))
        assertTrue(cueAt(now - MINUTE).needsAppWithin(5 * MINUTE, now))
    }

    @Test
    fun `a ringing or snoozed occurrence needs the app`() {
        RingState.entries.forEach { state ->
            assertTrue(SchedulerState(rings = listOf(Ring(1, now, true, state, now + 30 * MINUTE))).needsAppWithin(5 * MINUTE, now))
        }
    }

    @Test
    fun `later alarms and cues leave time for an update`() {
        assertFalse(SchedulerState().needsAppWithin(5 * MINUTE, now))
        assertFalse(occurrenceAt(now + 30 * MINUTE).needsAppWithin(5 * MINUTE, now))
        assertFalse(cueAt(now + 30 * MINUTE).needsAppWithin(5 * MINUTE, now))
    }
}
