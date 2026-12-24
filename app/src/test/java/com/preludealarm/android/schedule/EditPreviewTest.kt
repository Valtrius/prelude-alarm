package com.preludealarm.android.schedule

import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.ChangedTime
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.Pause
import com.preludealarm.android.model.SchedulerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

class EditPreviewTest {
    private val planner = Planner(ZoneOffset.UTC)

    // 2026-12-21 is a Monday.
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 12, day, hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun day(day: Int) = LocalDate.of(2026, 12, day)

    private val now = at(20, 22)
    private val daily = Alarm(1, 7, 30, days = (1..7).toSet())

    private fun saved(edit: AlarmEdit = AlarmEdit(daily), now: Long = this.now) = planner.save(SchedulerState(lastId = 1), edit, now)

    private fun preview(state: SchedulerState, edit: AlarmEdit = AlarmEdit(daily), now: Long = this.now) = EditPreview(planner, state, edit, now)

    private fun changed(day: Int, hour: Int) = AlarmEdit(daily, changedTimes = listOf(ChangedTime(day(day), LocalTime.of(hour, 0))))

    @Test
    fun `changes the time of the next occurrence, then restores it`() {
        val state = saved()
        val edit = preview(state).withNextAt(LocalTime.of(6, 0))
        assertEquals(changed(21, 6), edit)
        assertEquals(at(21, 6), preview(state, edit).next!!.alarmTime)
        assertEquals(LocalTime.of(6, 0), preview(state, edit).changedTime)
        assertEquals(AlarmEdit(daily), preview(state, edit).withNextAt(daily.time))

        val restored = preview(saved(edit)).withNextAt(daily.time)
        assertEquals(emptyList<ChangedTime>(), restored.changedTimes)
        assertNull(preview(saved(edit), restored).changedTime)
    }

    @Test
    fun `the next occurrence cannot ring at a time already past`() {
        val preview = preview(saved(), now = at(21, 7))
        assertFalse(preview.canRingNextAt(LocalTime.of(6, 59)))
        assertTrue(preview.canRingNextAt(LocalTime.of(7, 1)))
    }

    @Test
    fun `skipping counts from the next occurrence as it was edited`() {
        val now = at(21, 8)
        val state = saved(changed(21, 9), at(21, 7))
        assertEquals(day(22), preview(state, now = now).resumeAfterSkipping(1))

        // Its usual time is past, so the next occurrence is already the one of the day after.
        val restored = preview(state, now = now).withNextAt(daily.time)
        val skipped = preview(state, restored, now).let { it.withPause(it.resumeAfterSkipping(1)) }
        assertEquals(day(22), preview(state, restored, now).next!!.date)
        assertEquals(day(23), planner.save(state, skipped, now).occurrence(1)!!.date)
    }

    @Test
    fun `follows what another app changed meanwhile, unless it was edited too`() {
        val skipped = planner.cancelNext(saved(), listOf(1), now)
        assertEquals(day(22), preview(skipped).resumeOn)
        assertEquals(day(22), preview(skipped).next!!.date)
        assertEquals(AlarmEdit(daily), preview(skipped).withPause(day(22)))

        val resumed = preview(skipped).withPause(null)
        assertEquals(Pause(null), resumed.pause)
        assertEquals(day(21), preview(skipped, resumed).next!!.date)
        assertEquals(day(24), preview(skipped).nextIfPaused(day(24))!!.date)
    }

    @Test
    fun `an alarm that rings once can be dated from its next opportunity`() {
        val flight = AlarmEdit(Alarm(0, 4, 45, date = day(31)))
        val preview = preview(SchedulerState(), flight, at(21, 5))
        assertEquals(day(31), preview.next!!.date)
        assertEquals(day(22), preview.earliestDate)
        assertEquals(at(24, 4, 45), preview.nextIfDated(day(24))!!.alarmTime)
    }

    @Test
    fun `tells that the next occurrence has started and would send no cue`() {
        val alarm = daily.copy(cues = listOf(Cue(1, "heating", Anchor.ALARM_TIME, offsetMinutes = -30)))
        val state = saved(AlarmEdit(alarm))
        val now = at(21, 7, 10)
        assertFalse(preview(state, AlarmEdit(alarm), now).skipsCues)
        assertTrue(preview(state, AlarmEdit(alarm.copy(label = "Work")), now).skipsCues)
        assertFalse(preview(state, AlarmEdit(alarm.copy(label = "Work", cues = emptyList())), now).skipsCues)
    }
}
