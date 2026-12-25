package com.preludealarm.android.timer

import com.preludealarm.android.clock.Moment
import com.preludealarm.android.timer.TimerState.Companion.MINUTE
import com.preludealarm.android.timer.TimerState.Companion.RING_LIMIT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerStateTest {
    private val bootedAt = 1_000_000_000L
    private val start = 100 * MINUTE

    private fun moment(sinceBoot: Long, bootedAt: Long = this.bootedAt, boot: Int = 1) = Moment(sinceBoot, bootedAt + sinceBoot, boot)

    private val running = TimerState().catchUp(moment(start)).start(5 * MINUTE, "Tea", start)
    private val TimerState.only get() = timers.single()

    @Test
    fun `rings when it ends, until the limit`() {
        val end = start + 5 * MINUTE
        assertEquals(end, running.nextChange)
        assertEquals(TimerPhase.RUNNING, running.catchUp(moment(end - 1)).only.phase)

        val ringing = running.catchUp(moment(end))
        assertEquals(TimerPhase.RINGING, ringing.only.phase)
        assertEquals(end + RING_LIMIT, ringing.nextChange)

        val finished = ringing.catchUp(moment(end + RING_LIMIT))
        assertEquals(TimerPhase.FINISHED, finished.only.phase)
        assertNull(finished.nextChange)
        assertNull(finished.ringing)
    }

    @Test
    fun `a paused timer keeps what remains`() {
        val paused = running.pause(1, start + 2 * MINUTE)
        assertNull(paused.nextChange)
        assertEquals(3 * MINUTE, paused.catchUp(moment(start + 60 * MINUTE)).only.remaining(start + 60 * MINUTE))
        assertEquals(start + 63 * MINUTE, paused.resume(1, start + 60 * MINUTE).only.endsAt)
        assertEquals(5 * MINUTE, paused.reset(1).only.remaining(0))
    }

    @Test
    fun `a minute extends a running timer and restarts an ended one`() {
        assertEquals(6 * MINUTE, running.addMinute(1, start).only.remaining(start))

        val later = start + 7 * MINUTE
        val restarted = running.catchUp(moment(later)).addMinute(1, later).only
        assertEquals(TimerPhase.RUNNING, restarted.phase)
        assertEquals(MINUTE, restarted.remaining(later))
    }

    @Test
    fun `changing the phone's clock does not move the end`() {
        val changed = running.catchUp(moment(start + MINUTE, bootedAt = bootedAt + 60 * MINUTE))
        assertEquals(4 * MINUTE, changed.only.remaining(start + MINUTE))
    }

    @Test
    fun `keeps counting through a reboot`() {
        // Boots again 2 min after the timer started, one of which the phone spent off.
        val rebooted = running.catchUp(moment(MINUTE / 2, bootedAt = bootedAt + start + 2 * MINUTE - MINUTE / 2, boot = 2))
        assertEquals(TimerPhase.RUNNING, rebooted.only.phase)
        assertEquals(3 * MINUTE, rebooted.only.remaining(MINUTE / 2))
    }

    @Test
    fun `a timer that ended long before a reboot does not ring`() {
        val rebooted = running.catchUp(moment(MINUTE, bootedAt = bootedAt + start + 60 * MINUTE, boot = 2))
        assertEquals(TimerPhase.FINISHED, rebooted.only.phase)
    }

    @Test
    fun `the first timer that ended rings first`() {
        val both = running.start(MINUTE, "", start).catchUp(moment(start + 6 * MINUTE))
        assertEquals(2, both.ringing!!.id)
        assertEquals(1, both.remove(2).ringing!!.id)
    }

    @Test
    fun `recent timers are distinct, latest first, and follow a rename`() {
        val state = running.start(MINUTE, "", start).start(5 * MINUTE, "Tea", start)
        assertEquals(listOf(RecentTimer(5 * MINUTE, "Tea"), RecentTimer(MINUTE)), state.recents)
        assertEquals(listOf(RecentTimer(MINUTE, "Egg"), RecentTimer(5 * MINUTE, "Tea")), state.rename(2, "Egg").recents)
    }

    @Test
    fun `a pinned timer outlasts the recent ones and is not repeated among them`() {
        val tea = RecentTimer(5 * MINUTE, "Tea")
        val pinned = (1..20).fold(running.pin(tea)) { state, minutes -> state.start(minutes * MINUTE, "", start) }.start(5 * MINUTE, "Tea", start)
        assertEquals(listOf(tea), pinned.pinned)
        assertFalse(tea in pinned.recents)

        val unpinned = pinned.unpin(tea)
        assertEquals(emptyList<RecentTimer>(), unpinned.pinned)
        assertEquals(tea, unpinned.recents.first())
    }

    @Test
    fun `arranging the pinned timers keeps those missing from the order at the end`() {
        val (a, b, c) = listOf("A", "B", "C").map { RecentTimer(MINUTE, it) }
        val state = running.pin(a).pin(b).pin(c)
        assertEquals(listOf(c, a, b), state.arrangePinned(listOf(c, a, b)).pinned)
        assertEquals(listOf(c, a, b), state.arrangePinned(listOf(c, RecentTimer(1), a)).pinned)
    }

    @Test
    fun `replacing the pinned timers does not leave them among the recent ones`() {
        val (a, b, c) = listOf("A", "B", "C").map { RecentTimer(MINUTE, it) }
        val state = running.pin(a).start(MINUTE, "B", start).replacePinned(listOf(b, c, b))
        assertEquals(listOf(b, c), state.pinned)
        assertFalse(b in state.recents)
    }

    @Test
    fun `renaming one of the timers started from a pinned one leaves it for the others`() {
        val tea = RecentTimer(5 * MINUTE, "Tea")
        val renamed = running.pin(tea).start(5 * MINUTE, "Tea", start).rename(2, "Second tea")
        assertEquals(listOf(tea), renamed.pinned)
        assertEquals(listOf(RecentTimer(5 * MINUTE, "Second tea")), renamed.recents)
    }

    @Test
    fun `renaming one of the timers started from a recent one leaves it for the others`() {
        val renamed = running.start(5 * MINUTE, "Tea", start).rename(2, "Second tea")
        assertEquals(listOf(RecentTimer(5 * MINUTE, "Second tea"), RecentTimer(5 * MINUTE, "Tea")), renamed.recents)
    }

    @Test
    fun `a timer that ended restarts for its whole duration`() {
        val now = start + 6 * MINUTE
        val restarted = running.addMinute(1, start).catchUp(moment(now)).restart(1, now)
        assertEquals(5 * MINUTE, restarted.timers.single().remaining(now))
        assertEquals(5 * MINUTE, restarted.timers.single().length)
        assertEquals(null, restarted.ringing)
    }

    @Test
    fun `editing a pinned timer changes it in place and leaves the running ones`() {
        val (tea, egg, longTea) = listOf(RecentTimer(5 * MINUTE, "Tea"), RecentTimer(MINUTE, "Egg"), RecentTimer(6 * MINUTE, "Tea"))
        val pinned = running.start(6 * MINUTE, "Tea", start).pin(tea).pin(egg)
        val edited = pinned.editPinned(tea, longTea)
        assertEquals(listOf(longTea, egg), edited.pinned)
        assertFalse(longTea in edited.recents)
        assertEquals(pinned.timers, edited.timers)
        assertEquals(listOf(egg), edited.editPinned(longTea, egg).pinned)
        assertEquals(edited, edited.editPinned(tea, RecentTimer(2 * MINUTE)))
    }

    @Test
    fun `renaming a timer renames its pinned one in place`() {
        val egg = RecentTimer(5 * MINUTE, "Egg")
        val pinned = running.pin(RecentTimer(5 * MINUTE, "Tea")).pin(egg)
        assertEquals(listOf(RecentTimer(5 * MINUTE, "Green tea"), egg), pinned.rename(1, "Green tea").pinned)
        assertEquals(listOf(egg), pinned.rename(1, "Egg").pinned)
    }

    @Test
    fun `a removed timer comes back at its place, still counting`() {
        val state = running.start(3 * MINUTE, "", start).start(MINUTE, "", start)
        val restored = state.remove(2).restore(state.timers[1])
        assertEquals(state.timers, restored.timers)
        assertEquals(TimerPhase.RINGING, restored.catchUp(moment(start + 3 * MINUTE)).timers[1].phase)
    }

    @Test
    fun `the end follows a change of the phone's clock`() {
        assertEquals(bootedAt + start + 5 * MINUTE, running.endOf(running.only))
        val changed = running.catchUp(moment(start + MINUTE, bootedAt = bootedAt + 60 * MINUTE))
        assertEquals(bootedAt + start + 65 * MINUTE, changed.endOf(changed.only))
    }

    @Test
    fun `only a timer ringing or about to needs the app`() {
        assertTrue(running.needsAppWithin(5 * MINUTE, start + 1))
        assertFalse(running.needsAppWithin(5 * MINUTE, start))
        assertFalse(running.pause(1, start + 1).needsAppWithin(5 * MINUTE, start + 1))
        assertTrue(running.catchUp(moment(start + 6 * MINUTE)).needsAppWithin(0, start + 6 * MINUTE))
    }

    private val laundry = RecentTimer(5 * MINUTE, "Laundry", TimerCue("laundry-done", retryWindowMinutes = 30))
    private val withCue = TimerState().catchUp(moment(start)).start(laundry.duration, laundry.label, start, laundry.cue)
    private val TimerState.cueTimes get() = dueCues.map { it.cueName to it.fireAt }

    @Test
    fun `sends its cue once, when it ends`() {
        val end = start + 5 * MINUTE
        assertTrue(withCue.catchUp(moment(end - 1)).dueCues.isEmpty())

        val ended = withCue.catchUp(moment(end)).catchUp(moment(end + MINUTE)).catchUp(moment(end + RING_LIMIT))
        val cue = ended.dueCues.single()
        assertEquals("laundry-done" to bootedAt + end, cue.cueName to cue.fireAt)
        assertEquals("Laundry" to bootedAt + end + 30 * MINUTE, cue.alarmLabel to cue.deadline)
        assertTrue(running.catchUp(moment(end)).dueCues.isEmpty())
    }

    @Test
    fun `its cue follows the end when it moves`() {
        val resumed = withCue.pause(1, start + MINUTE).resume(1, start + 60 * MINUTE).addMinute(1, start + 60 * MINUTE)
        val end = start + 65 * MINUTE
        assertTrue(resumed.catchUp(moment(end - 1)).dueCues.isEmpty())
        val ringing = resumed.catchUp(moment(end))
        assertEquals(listOf("laundry-done" to bootedAt + end), ringing.cueTimes)

        val again = ringing.copy(dueCues = emptyList()).addMinute(1, end + MINUTE).catchUp(moment(end + 2 * MINUTE))
        assertEquals(listOf("laundry-done" to bootedAt + end + 2 * MINUTE), again.cueTimes)
    }

    @Test
    fun `a timer deleted before it ends sends nothing`() {
        assertTrue(withCue.remove(1).catchUp(moment(start + 60 * MINUTE)).dueCues.isEmpty())
    }

    @Test
    fun `a cue whose time passed while the phone was off keeps its time`() {
        val rebooted = withCue.catchUp(moment(MINUTE, bootedAt = bootedAt + start + 20 * MINUTE, boot = 2))
        assertEquals(TimerPhase.FINISHED, rebooted.only.phase)
        assertEquals(listOf("laundry-done" to bootedAt + start + 5 * MINUTE), rebooted.cueTimes)
    }

    @Test
    fun `a running timer keeps the cue it started with, and an unpinned one its own`() {
        val pinned = withCue.pin(laundry)
        val edited = pinned.editPinned(laundry, laundry.copy(cue = TimerCue("dryer")))
        assertEquals(listOf("laundry-done"), edited.catchUp(moment(start + 5 * MINUTE)).dueCues.map { it.cueName })
        assertEquals(setOf("laundry-done", "dryer"), edited.cueNames)
        assertEquals(listOf(laundry), pinned.unpin(laundry).recents)
    }

    @Test
    fun `the same duration and name without the cue is another timer`() {
        val plain = withCue.pin(laundry).start(laundry.duration, laundry.label, start)
        assertEquals(listOf(laundry.copy(cue = null)), plain.recents)
        assertNull(plain.timers.first().cue)
    }
}
