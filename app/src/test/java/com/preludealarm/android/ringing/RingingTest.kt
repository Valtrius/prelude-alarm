package com.preludealarm.android.ringing

import com.preludealarm.android.clock.Moment
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.EarlyRing
import com.preludealarm.android.model.RingingOptions
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.schedule.Planner
import com.preludealarm.android.timer.RecentTimer
import com.preludealarm.android.timer.TimerSound
import com.preludealarm.android.timer.TimerState
import com.preludealarm.android.timer.TimerState.Companion.MINUTE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class RingingTest {
    private val planner = Planner(ZoneOffset.UTC)
    private val alarmTime = LocalDateTime.of(2026, 12, 21, 7, 30).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val alarm = Alarm(1, 7, 30, label = "Work", soundUri = "content://sound", vibrate = false, fadeInSeconds = 30, ringMinutes = 5)

    private val planned = planner.save(SchedulerState(), alarm, alarmTime - 60 * MINUTE)
    private val ringingAlarm = planner.reconcile(planned, alarmTime).state

    private fun timers(sinceBoot: Long, change: TimerState.() -> TimerState = { this }) = TimerState().catchUp(Moment(0, 0, 1))
        .start(RecentTimer(1 * MINUTE, "Tea"), 0).start(RecentTimer(2 * MINUTE, "Eggs"), 0).catchUp(Moment(sinceBoot, sinceBoot, 1)).change()

    @Test
    fun `nothing rings before its time`() {
        assertNull(ringing(planned, timers(0)))
    }

    @Test
    fun `an alarm rings its own way`() {
        val ringing = ringing(ringingAlarm, TimerState()) as Ringing.OfAlarm
        assertEquals("Work", ringing.label)
        assertEquals(Ringing.Sound("content://sound", vibrate = false, fadeInSeconds = 30), ringing.sound)
        assertEquals(listOf(RingingAction.SNOOZE, RingingAction.DISMISS), ringing.actions)
    }

    @Test
    fun `an early ring has its own sound, time and snooze`() {
        val early = alarm.copy(earlyRings = listOf(EarlyRing(1, 20, RingingOptions("content://birds", fadeInSeconds = 60, snoozeMinutes = 5))))
        val state = planner.reconcile(planner.save(SchedulerState(), early, alarmTime - 60 * MINUTE), alarmTime - 20 * MINUTE).state
        val ringing = ringing(state, TimerState()) as Ringing.OfAlarm
        assertEquals(Ringing.Sound("content://birds", vibrate = true, fadeInSeconds = 60), ringing.sound)
        assertEquals(alarmTime - 20 * MINUTE, ringing.setFor)
        assertEquals(5, ringing.options.snoozeMinutes)
        assertEquals(alarmTime, (ringing(ringingAlarm, TimerState()) as Ringing.OfAlarm).setFor)
    }

    @Test
    fun `an alarm takes over a timer, which rings again once it is snoozed or dismissed`() {
        val timers = timers(1 * MINUTE)
        val timer = ringing(planned, timers)
        assertEquals("Tea", timer?.label)
        assertEquals("Work", ringing(ringingAlarm, timers)?.label)
        assertEquals(timer, ringing(planner.snooze(ringingAlarm, 1, alarmTime), timers))
        assertEquals(timer, ringing(planner.dismiss(ringingAlarm, 1, alarmTime), timers))
    }

    @Test
    fun `a timer rings with its own sound, or the timers' one`() {
        fun soundOf(timer: RecentTimer) = ringing(planned, TimerState().catchUp(Moment(0, 0, 1)).start(timer, 0).catchUp(Moment(MINUTE, MINUTE, 1)))!!.sound
        val default = soundOf(RecentTimer(MINUTE, "Tea"))
        assertNull(default.uri)
        assertNotNull(default.fallback)
        assertEquals(default.copy(uri = "content://birds"), soundOf(RecentTimer(MINUTE, "Tea", sound = TimerSound("content://birds", "Birds"))))
    }

    @Test
    fun `timers ring one after the other`() {
        val first = ringing(planned, timers(2 * MINUTE))!!
        val second = ringing(planned, timers(2 * MINUTE) { remove(first.id.of) })!!
        assertEquals(listOf("Tea", "Eggs"), listOf(first.label, second.label))
        assertNotEquals(first.id, second.id)
    }

    @Test
    fun `editing what rings keeps the same ringing`() {
        val edited = planner.save(ringingAlarm, alarm.copy(label = "Gym", soundUri = null), alarmTime + 1_000)
        assertEquals(ringing(ringingAlarm, TimerState())!!.id, ringing(edited, TimerState())!!.id)

        val renamed = timers(1 * MINUTE) { rename(1, "Coffee") }
        assertEquals("Coffee", ringing(planned, renamed)!!.label)
        assertEquals(ringing(planned, timers(1 * MINUTE))!!.id, ringing(planned, renamed)!!.id)
    }

    @Test
    fun `ringing again after a snooze or an added minute is a new ringing`() {
        val snoozed = planner.snooze(ringingAlarm, 1, alarmTime)
        val again = planner.reconcile(snoozed, alarmTime + 10 * MINUTE).state
        assertNotEquals(ringing(ringingAlarm, TimerState())!!.id, ringing(again, TimerState())!!.id)

        val extended = timers(1 * MINUTE) { remove(2).addMinute(1, 1 * MINUTE) }
        assertNull(ringing(planned, extended))
        assertNotEquals(ringing(planned, timers(1 * MINUTE))!!.id, ringing(planned, extended.catchUp(Moment(2 * MINUTE, 2 * MINUTE, 1)))!!.id)
    }
}
