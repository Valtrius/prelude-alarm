package com.preludealarm.android.stopwatch

import com.preludealarm.android.clock.Moment
import kotlinx.serialization.Serializable

@Serializable
data class StopwatchState(
    /** When it would have started had it never been paused, in time since boot. Null while it does not run. */
    val runningSince: Long? = null,
    val pausedElapsed: Long = 0,
    /** The elapsed time at the end of each lap. */
    val laps: List<Long> = emptyList(),
    val boot: Int = 0,
    /** Wall time of the [boot] that [runningSince] is measured from. */
    val bootedAt: Long = 0,
) {
    val running: Boolean get() = runningSince != null

    val lapDurations: List<Long> get() = laps.mapIndexed { index, end -> end - (laps.getOrNull(index - 1) ?: 0) }

    fun elapsed(now: Long): Long = if (runningSince == null) pausedElapsed else (now - runningSince).coerceAtLeast(0)

    /** Accounts for a reboot since the last change. */
    fun catchUp(moment: Moment): StopwatchState {
        val currentBoot = moment.wall - moment.sinceBoot
        val shift = if (boot == moment.boot) 0 else bootedAt - currentBoot
        return copy(boot = moment.boot, bootedAt = currentBoot, runningSince = runningSince?.plus(shift))
    }

    /** Starts it, or resumes it if paused. */
    fun start(now: Long) = if (running) this else copy(runningSince = now - pausedElapsed)

    fun pause(now: Long) = copy(runningSince = null, pausedElapsed = elapsed(now))

    fun lap(now: Long) = if (running) copy(laps = laps + elapsed(now)) else this

    fun reset() = copy(runningSince = null, pausedElapsed = 0, laps = emptyList())
}
