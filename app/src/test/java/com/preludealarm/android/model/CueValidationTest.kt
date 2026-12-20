package com.preludealarm.android.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CueValidationTest {
    private val alarm = Alarm(1, 7, 30, cues = listOf(Cue(1, "coffee", Anchor.DISMISSAL, 10)))

    @Test
    fun `accepts a valid cue`() {
        assertTrue(alarm.cueProblems(Cue(2, "heating_on-1", Anchor.ALARM_TIME, -30)).isEmpty())
    }

    @Test
    fun `rejects invalid names and duplicates`() {
        assertEquals(listOf(CueProblem.INVALID_NAME), alarm.cueProblems(Cue(2, "Heating", Anchor.ALARM_TIME, 0)))
        assertEquals(listOf(CueProblem.INVALID_NAME), alarm.cueProblems(Cue(2, "a/b", Anchor.ALARM_TIME, 0)))
        assertEquals(listOf(CueProblem.DUPLICATE_NAME), alarm.cueProblems(Cue(2, "coffee", Anchor.ALARM_TIME, 0)))
    }

    @Test
    fun `dismissal cues only follow the dismissal of a ringing alarm`() {
        assertEquals(listOf(CueProblem.NEGATIVE_DISMISSAL_OFFSET), alarm.cueProblems(Cue(2, "x", Anchor.DISMISSAL, -5)))
        val silent = alarm.copy(silent = true)
        assertEquals(listOf(CueProblem.DISMISSAL_ON_SILENT), silent.cueProblems(silent.cues.single()))
    }

    @Test
    fun `limits offsets to twelve hours`() {
        assertEquals(listOf(CueProblem.OFFSET_TOO_LARGE), alarm.cueProblems(Cue(2, "x", Anchor.ALARM_TIME, -721)))
    }
}
