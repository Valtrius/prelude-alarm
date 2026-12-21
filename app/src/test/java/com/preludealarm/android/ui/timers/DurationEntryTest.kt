package com.preludealarm.android.ui.timers

import org.junit.Assert.assertEquals
import org.junit.Test

class DurationEntryTest {
    private fun typed(digits: String) = DurationEntry().type(digits)

    @Test
    fun `digits fill from the seconds`() {
        assertEquals(90_000L, typed("130").millis)
        assertEquals(90_000L, typed("90").millis)
        assertEquals((1 * 3600 + 23 * 60 + 45) * 1000L, typed("12345").millis)
    }

    @Test
    fun `leading zeros and extra digits are ignored`() {
        assertEquals("", typed("00").digits)
        assertEquals("500", typed("0500").digits)
        assertEquals("123456", typed("1234567").digits)
        assertEquals("123450", typed("12345").type("00").digits)
    }

    @Test
    fun `backspace removes the last digit`() {
        assertEquals("1", typed("12").backspace().digits)
        assertEquals("", typed("").backspace().digits)
    }

    @Test
    fun `text field edits type and delete digits`() {
        assertEquals("125", typed("12").edit("125").digits)
        assertEquals("1", typed("12").edit("1").digits)
        assertEquals("", typed("").edit("0").digits)
        assertEquals("123456", typed("123456").edit("1234567").digits)
        assertEquals("12", typed("12").edit("12,").digits)
    }
}
