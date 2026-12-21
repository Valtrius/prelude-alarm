package com.preludealarm.android.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeedMeterTest {
    private var millis = 0L
    private val meter = SpeedMeter { millis * 1_000_000 }

    private fun measureAt(time: Long, received: Long): Long? {
        millis = time
        return meter.measure(received)
    }

    @Test
    fun `follows the speed of the last window`() {
        assertNull(measureAt(100, 10_000))
        assertEquals(100_000L, measureAt(500, 50_000))
        assertEquals(100_000L, measureAt(700, 60_000))
        assertEquals(20_000L, measureAt(1_500, 70_000))
    }
}
