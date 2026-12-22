package com.preludealarm.android.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class ClockRequestTest {
    @Test
    fun `days are converted from Calendar to ISO`() {
        assertEquals(setOf(1, 6, 7), isoDays(listOf(Calendar.MONDAY, Calendar.SATURDAY, Calendar.SUNDAY)))
        assertEquals(emptySet<Int>(), isoDays(listOf(0, 8)))
    }
}
