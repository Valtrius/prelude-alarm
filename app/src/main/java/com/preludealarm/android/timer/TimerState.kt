package com.preludealarm.android.timer

import com.preludealarm.android.clock.Moment
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.CueJob
import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.math.abs

@Serializable
data class Timer(
    val id: Long,
    val duration: Long,
    val label: String = "",
    val phase: TimerPhase = TimerPhase.RUNNING,
    /** When it ends or ended, in time since boot. Unused while paused. */
    val endsAt: Long = 0,
    val pausedRemaining: Long = 0,
    /** What progress is measured against: the duration and the minutes added to it. */
    val length: Long = duration,
    val cue: TimerCue? = null,
) {
    val asRecent: RecentTimer get() = RecentTimer(duration, label, cue)

    /** Negative once the timer has ended. */
    fun remaining(now: Long): Long = if (phase == TimerPhase.PAUSED) pausedRemaining else endsAt - now
}

/** [FINISHED] is a timer that rang without being stopped. */
@Serializable
enum class TimerPhase { RUNNING, PAUSED, RINGING, FINISHED }

@Serializable
data class RecentTimer(val duration: Long, val label: String = "", val cue: TimerCue? = null)

/** The cue a timer sends each time it ends. */
@Serializable
data class TimerCue(val name: String, val retryWindowMinutes: Int = Cue.DEFAULT_RETRY_WINDOW_MINUTES) {
    val isValid: Boolean get() = Cue.isValidName(name) && retryWindowMinutes > 0
}

@Serializable
data class TimerState(
    val timers: List<Timer> = emptyList(),
    /** Kept until unpinned, unlike [recents] which make room for the next ones. */
    val pinned: List<RecentTimer> = emptyList(),
    val recents: List<RecentTimer> = emptyList(),
    val lastId: Long = 0,
    val boot: Int = 0,
    /** Wall time of the [boot] the timers' times are measured from. */
    val bootedAt: Long = 0,
    /** Those of the timers that ended, until the queue that publishes them has them. */
    val dueCues: List<CueJob> = emptyList(),
) {
    val cueNames: Set<String> get() = (timers.map { it.cue } + (pinned + recents).map { it.cue }).mapNotNullTo(mutableSetOf()) { it?.name }

    /** The timer to show as ringing, the first that ended. */
    val ringing: Timer? get() = timers.filter { it.phase == TimerPhase.RINGING }.minByOrNull { it.endsAt }

    val finished: List<Timer> get() = timers.filter { it.phase == TimerPhase.FINISHED }

    /** When [timer] ends, in wall time. */
    fun endOf(timer: Timer): Long = bootedAt + timer.endsAt

    /** When a timer ends or stops ringing on its own. */
    val nextChange: Long?
        get() = timers.mapNotNull {
            when (it.phase) {
                TimerPhase.RUNNING -> it.endsAt
                TimerPhase.RINGING -> it.endsAt + RING_LIMIT
                TimerPhase.PAUSED, TimerPhase.FINISHED -> null
            }
        }.minOrNull()

    /** Accounts for a reboot, then for the timers that ended or rang long enough since the last change. */
    fun catchUp(moment: Moment): TimerState {
        val currentBoot = moment.wall - moment.sinceBoot
        val shift = if (boot == moment.boot) 0 else bootedAt - currentBoot
        // Both clocks are not read at the same instant: a small difference is not a clock change.
        val sameBoot = boot == moment.boot && abs(bootedAt - currentBoot) < CLOCK_JITTER
        val caughtUp = copy(
            boot = moment.boot,
            bootedAt = if (sameBoot) bootedAt else currentBoot,
            timers = timers.map { timer ->
                if (timer.phase == TimerPhase.PAUSED) return@map timer
                val shifted = timer.copy(endsAt = timer.endsAt + shift)
                val overtime = moment.sinceBoot - shifted.endsAt
                when {
                    timer.phase == TimerPhase.FINISHED || overtime < 0 -> shifted
                    overtime < RING_LIMIT -> shifted.copy(phase = TimerPhase.RINGING)
                    else -> shifted.copy(phase = TimerPhase.FINISHED)
                }
            },
        )
        val ended = timers.zip(caughtUp.timers).filter { (before, after) -> before.phase == TimerPhase.RUNNING && after.phase != TimerPhase.RUNNING }
        return caughtUp.copy(dueCues = dueCues + ended.mapNotNull { (_, timer) -> timer.cue?.let { caughtUp.cueJob(timer, it) } })
    }

    private fun cueJob(timer: Timer, cue: TimerCue): CueJob {
        val end = endOf(timer)
        return CueJob(UUID.randomUUID().toString(), CueJob.NO_ALARM, end, timer.label, cue.name, fireAt = end, deadline = end + cue.retryWindowMinutes * MINUTE)
    }

    fun start(duration: Long, label: String, now: Long, cue: TimerCue? = null): TimerState {
        val timer = Timer(lastId + 1, duration, label, endsAt = now + duration, cue = cue)
        return copy(timers = listOf(timer) + timers, lastId = timer.id).withRecent(timer.asRecent)
    }

    fun pause(id: Long, now: Long) = change(id) {
        if (it.phase == TimerPhase.RUNNING) it.copy(phase = TimerPhase.PAUSED, pausedRemaining = it.endsAt - now) else it
    }

    fun resume(id: Long, now: Long) = change(id) {
        if (it.phase == TimerPhase.PAUSED) it.copy(phase = TimerPhase.RUNNING, endsAt = now + it.pausedRemaining) else it
    }

    /** Puts a paused timer back to its duration. */
    fun reset(id: Long) = change(id) {
        if (it.phase == TimerPhase.PAUSED) it.copy(pausedRemaining = it.duration, length = it.duration) else it
    }

    /** Runs a timer again for its whole duration. */
    fun restart(id: Long, now: Long) = change(id) {
        it.copy(phase = TimerPhase.RUNNING, endsAt = now + it.duration, length = it.duration)
    }

    /** Extends a running timer, or runs one that has ended for another minute. */
    fun addMinute(id: Long, now: Long) = change(id) {
        when (it.phase) {
            TimerPhase.RUNNING -> it.copy(endsAt = it.endsAt + MINUTE, length = it.length + MINUTE)
            TimerPhase.PAUSED -> it.copy(pausedRemaining = it.pausedRemaining + MINUTE, length = it.length + MINUTE)
            TimerPhase.RINGING, TimerPhase.FINISHED -> it.copy(phase = TimerPhase.RUNNING, endsAt = now + MINUTE, length = MINUTE)
        }
    }

    fun rename(id: Long, label: String): TimerState {
        val timer = timers.firstOrNull { it.id == id } ?: return this
        val old = timer.asRecent
        val new = old.copy(label = label)
        val renamed = change(id) { it.copy(label = label) }
        return when (old) {
            // The others started from it keep it.
            in renamed.timers.map { it.asRecent } -> renamed.withRecent(new)
            in pinned -> renamed.editPinned(old, new)
            else -> renamed.copy(recents = recents - old).withRecent(new)
        }
    }

    fun pin(recent: RecentTimer) = copy(pinned = pinned - recent + recent, recents = recents - recent)

    fun unpin(recent: RecentTimer) = copy(pinned = pinned - recent).withRecent(recent)

    fun editPinned(old: RecentTimer, new: RecentTimer) =
        if (old in pinned) copy(pinned = pinned.map { if (it == old) new else it }.distinct(), recents = recents - new) else this

    /** Pinned timers missing from [order] go to the end. */
    fun arrangePinned(order: List<RecentTimer>) = copy(pinned = order.filter { it in pinned } + (pinned - order.toSet()))

    fun replacePinned(pinned: List<RecentTimer>) = copy(pinned = pinned.distinct(), recents = recents - pinned.toSet())

    fun forget(recent: RecentTimer) = copy(recents = recents - recent)

    fun remove(id: Long) = copy(timers = timers.filterNot { it.id == id })

    /** Brings back a removed [timer] at its place, as if it had never stopped counting. */
    fun restore(timer: Timer) = copy(timers = (remove(timer.id).timers + timer).sortedByDescending { it.id })

    /** Replacing the app kills it for a few seconds, which delays a timer ringing or about to. */
    fun needsAppWithin(margin: Long, now: Long): Boolean =
        timers.any { it.phase == TimerPhase.RINGING || (it.phase == TimerPhase.RUNNING && it.endsAt - now < margin) }

    private fun change(id: Long, transform: (Timer) -> Timer) = copy(timers = timers.map { if (it.id == id) transform(it) else it })

    private fun withRecent(recent: RecentTimer) =
        if (recent in pinned) this else copy(recents = (listOf(recent) + (recents - recent)).take(MAX_RECENTS))

    companion object {
        const val MINUTE = 60_000L
        const val RING_LIMIT = 10 * MINUTE
        const val MAX_RECENTS = 8
        private const val CLOCK_JITTER = 1_000L
    }
}
