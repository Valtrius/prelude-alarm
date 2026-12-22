package com.preludealarm.android.ui.alarms

import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.Occurrence
import com.preludealarm.android.schedule.Planner.Companion.MINUTE
import com.preludealarm.android.ui.alarms.DismissedStep.CueSent
import com.preludealarm.android.ui.alarms.DismissedStep.Dismissal
import com.preludealarm.android.ui.alarms.DismissedStep.Ringing
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class EarlyDismissalStepsTest {
    private val alarmTime = 100 * MINUTE
    private val now = 80 * MINUTE
    private val alarm = Alarm(
        1, 6, 30,
        cues = listOf(
            Cue(1, "lights", Anchor.ALARM_TIME, 0),
            Cue(2, "heating", Anchor.ALARM_TIME, -45),
            Cue(3, "shutters", Anchor.ALARM_TIME, -15),
            Cue(4, "coffee", Anchor.DISMISSAL, 0),
            Cue(5, "radio", Anchor.DISMISSAL, 10),
        ),
    )

    private fun occurrence(cuesEnabled: Boolean) = Occurrence(1, LocalDate.of(2026, 12, 21), alarmTime, cuesEnabled)

    @Test
    fun `follows the clock, with dismissal cues counted from now`() {
        assertEquals(
            listOf(
                CueSent("heating", 55 * MINUTE, past = true),
                Dismissal(now),
                CueSent("coffee", now),
                CueSent("shutters", 85 * MINUTE),
                CueSent("radio", 90 * MINUTE),
                Ringing(alarmTime),
                CueSent("lights", alarmTime),
            ),
            earlyDismissalSteps(alarm, occurrence(cuesEnabled = true), now),
        )
    }

    @Test
    fun `shows no cue when the occurrence sends none`() {
        assertEquals(listOf(Dismissal(now), Ringing(alarmTime)), earlyDismissalSteps(alarm, occurrence(cuesEnabled = false), now))
    }
}
