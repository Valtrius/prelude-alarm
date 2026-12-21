package com.preludealarm.android.ui.alarms

import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.Cue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CueStripLayoutTest {
    private fun layout(vararg cues: Pair<Anchor, Int>) =
        CueStripLayout(Alarm(1, 6, 30, cues = cues.mapIndexed { index, (anchor, offset) -> Cue(index + 1L, "cue-$index", anchor, offset) }))

    @Test
    fun `spreads earlier cues to scale from the start of the line`() {
        val before = layout(Anchor.ALARM_TIME to -30, Anchor.ALARM_TIME to -60).before
        assertEquals(0f, before[0], 0.001f)
        assertEquals(CueStripLayout.ALARM / 2, before[1], 0.001f)
    }

    @Test
    fun `keeps a cue sent just before the alarm apart from it`() {
        assertEquals(CueStripLayout.ALARM - CueStripLayout.MIN_GAP, layout(Anchor.ALARM_TIME to -720, Anchor.ALARM_TIME to -1).before.last(), 0.001f)
    }

    @Test
    fun `puts dismissal cues after those sent at a known time`() {
        val layout = layout(Anchor.DISMISSAL to 0, Anchor.ALARM_TIME to 15)
        assertTrue(layout.after.single() > CueStripLayout.ALARM)
        assertTrue(layout.dismissal.single() > layout.after.single())
    }

    @Test
    fun `fits any number of cues`() {
        val last = layout(*Array(20) { Anchor.DISMISSAL to it }).dismissal.last()
        assertEquals(1f, last, 0.001f)
    }
}
