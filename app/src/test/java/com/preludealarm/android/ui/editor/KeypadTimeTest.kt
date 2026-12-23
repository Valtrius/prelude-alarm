package com.preludealarm.android.ui.editor

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeypadTimeTest {
    private fun typed(digits: String, from: KeypadTime = KeypadTime()) = digits.fold(from) { entry, digit -> entry.type(digit) }

    @Test
    fun `fills from the right`() {
        val entry = typed("730")
        assertEquals(7, entry.hour)
        assertEquals(30, entry.minute)
        assertTrue(entry.isValid(is24Hour = true))
    }

    @Test
    fun `backspace removes the last digit`() {
        val entry = typed("730").backspace()
        assertEquals(0, entry.hour)
        assertEquals(73, entry.minute)
        assertFalse(entry.isValid(is24Hour = true))
    }

    @Test
    fun `past four digits the oldest one is dropped`() {
        val entry = typed("12345")
        assertEquals(23, entry.hour)
        assertEquals(45, entry.minute)
    }

    @Test
    fun `applies keyboard edits`() {
        val shown = KeypadTime.showing(7, 30)
        assertEquals("6", shown.edit("07306").digits)
        assertEquals("073", shown.edit("073").digits)
        assertEquals("3456", typed("1234").edit("123456").digits)
        assertEquals("12", typed("1234").edit("12").digits)
        assertEquals("815", typed("12").edit("815").digits)
    }

    @Test
    fun `an existing time is replaced by the first digit typed`() {
        val entry = typed("615", KeypadTime.showing(7, 30))
        assertEquals(6, entry.hour)
        assertEquals(15, entry.minute)
    }

    @Test
    fun `an existing time is still replaced once the screen is recreated`() {
        val restored = with(KeypadTime.SAVER) { SaverScope { true }.save(KeypadTime.showing(7, 31))!!.let(::restore)!! }
        assertEquals("615", typed("615", restored).digits)
    }

    @Test
    fun `validates hours for the clock format`() {
        assertFalse(typed("2400").isValid(is24Hour = true))
        assertTrue(typed("1230").isValid(is24Hour = false))
        assertFalse(typed("1330").isValid(is24Hour = false))
        assertFalse(typed("0030").isValid(is24Hour = false))
    }
}
