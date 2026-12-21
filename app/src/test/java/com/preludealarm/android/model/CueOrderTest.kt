package com.preludealarm.android.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class CueOrderTest {
    @Test
    fun `orders cues as they are sent, dismissal ones last`() {
        val cues = listOf(
            Cue(1, "coffee", Anchor.DISMISSAL, 0),
            Cue(2, "radio", Anchor.ALARM_TIME, 5),
            Cue(3, "heating", Anchor.ALARM_TIME, -45),
        )
        assertEquals(listOf("heating", "radio", "coffee"), Alarm(1, 6, 30, cues = cues).cuesInOrder().map { it.name })
    }

    @Test
    fun `sends an early cue on the day before`() {
        assertEquals(LocalTime.of(23, 40), Alarm(1, 0, 10).cueTime(Cue(1, "heating", Anchor.ALARM_TIME, -30)))
    }
}
