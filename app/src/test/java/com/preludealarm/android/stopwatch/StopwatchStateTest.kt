package com.preludealarm.android.stopwatch

import com.preludealarm.android.clock.Moment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class StopwatchStateTest {
    private val bootedAt = 1_000_000_000L
    private val started = StopwatchState().catchUp(Moment(10_000, bootedAt + 10_000, 1)).start(10_000)

    @Test
    fun `does not count while paused`() {
        val paused = started.pause(15_000)
        assertEquals(5_000, paused.elapsed(60_000))
        assertEquals(7_000, paused.start(60_000).elapsed(62_000))
    }

    @Test
    fun `starting or pausing twice changes nothing`() {
        assertEquals(started, started.start(12_000))
        assertEquals(started.pause(15_000), started.pause(15_000).pause(20_000))
    }

    @Test
    fun `laps follow each other and are not taken while paused`() {
        val laps = started.lap(13_000).lap(17_000).pause(18_000).lap(19_000).start(30_000).lap(31_000)
        assertEquals(listOf(3_000L, 7_000L, 9_000L), laps.laps)
        assertEquals(listOf(3_000L, 4_000L, 2_000L), laps.lapDurations)
    }

    @Test
    fun `reset clears the time and the laps`() {
        val reset = started.lap(13_000).pause(15_000).reset()
        assertFalse(reset.running)
        assertEquals(0, reset.elapsed(60_000))
        assertEquals(emptyList<Long>(), reset.laps)
    }

    @Test
    fun `changing the phone's clock does not change the elapsed time`() {
        assertEquals(5_000, started.catchUp(Moment(15_000, bootedAt + 3_600_000 + 15_000, 1)).elapsed(15_000))
    }

    @Test
    fun `keeps counting through a reboot`() {
        // Boots again 60 s after it started, 2 s before this moment.
        val rebooted = started.catchUp(Moment(2_000, bootedAt + 10_000 + 62_000, 2))
        assertEquals(62_000, rebooted.elapsed(2_000))
        assertEquals(5_000, started.pause(15_000).catchUp(Moment(2_000, bootedAt + 72_000, 2)).elapsed(2_000))
    }
}
