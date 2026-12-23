package com.preludealarm.android.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NewEarlyRingTest {
    private fun alarm(vararg minutes: Int) =
        Alarm(1, 7, 0, snoozeMinutes = 15, earlyRings = minutes.mapIndexed { index, it -> EarlyRing(index + 1L, it, RingingOptions(snoozeMinutes = it)) })

    @Test
    fun `is placed before the others and rings like the one it precedes`() {
        assertEquals(EarlyRing(1, 10, RingingOptions(snoozeMinutes = 15)), alarm().newEarlyRing())
        assertEquals(EarlyRing(3, 30, RingingOptions(snoozeMinutes = 20)), alarm(20, 10).newEarlyRing())
    }

    @Test
    fun `takes the earliest room left once the limit is reached`() {
        assertEquals(120, alarm(115).newEarlyRing()!!.minutesBefore)
        assertEquals(118, alarm(120, 119).newEarlyRing()!!.minutesBefore)
        assertNull(alarm(*(1..120).toList().toIntArray()).newEarlyRing())
    }
}
