package com.preludealarm.android.ui.timers

import androidx.compose.runtime.saveable.SaverScope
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

    @Test
    fun `an existing duration is shown as if typed`() {
        assertEquals("130", DurationEntry.showing(90_000).digits)
        assertEquals("10000", DurationEntry.showing(3_600_000).digits)
        assertEquals("999999", DurationEntry.showing(typed("999999").millis).digits)
    }

    @Test
    fun `an existing duration is replaced by the first digit typed`() {
        val shown = DurationEntry.showing(5 * 60_000)
        assertEquals("700", shown.type("7").type("00").digits)
        assertEquals("", shown.type("0").digits)
        assertEquals("50", shown.backspace().digits)
        assertEquals("7", shown.edit("5007").digits)
        assertEquals("50", shown.edit("50").digits)
        assertEquals("500", shown.edit("500").digits)
    }

    @Test
    fun `an existing duration is still replaced once the screen is recreated`() {
        val restored = with(DurationEntry.SAVER) { SaverScope { true }.save(DurationEntry.showing(5 * 60_000))!!.let(::restore)!! }
        assertEquals("7", restored.type("7").digits)
    }
}
