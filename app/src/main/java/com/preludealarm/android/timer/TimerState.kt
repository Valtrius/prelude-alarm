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
    val sound: TimerSound? = null,
    /** The pinned timer it was started from, which may have changed or be gone since. */
    val pinnedId: String? = null,
) {
    val asRecent: RecentTimer get() = RecentTimer(duration, label, cue, sound)

    /** Negative once the timer has ended. */
    fun remaining(now: Long): Long = if (phase == TimerPhase.PAUSED) pausedRemaining else endsAt - now
}

/** [FINISHED] is a timer that rang without being stopped. */
@Serializable
enum class TimerPhase { RUNNING, PAUSED, RINGING, FINISHED }

@Serializable
data class RecentTimer(val duration: Long, val label: String = "", val cue: TimerCue? = null, val sound: TimerSound? = null)

/** The cue a timer sends each time it ends. */
@Serializable
data class TimerCue(val name: String, val retryWindowMinutes: Int = Cue.DEFAULT_RETRY_WINDOW_MINUTES) {
    val isValid: Boolean get() = Cue.isValidName(name) && retryWindowMinutes > 0
}

/** What a timer rings with instead of the default timer sound. */
@Serializable
data class TimerSound(val uri: String, val title: String? = null)

@Serializable
data class TimerState(
    val timers: List<Timer> = emptyList(),
    /** Kept until unpinned, unlike [recents] which make room for the next ones. */
    val pinned: List<PinnedTimer> = emptyList(),
    /** The last ones unpinned, so that pinning one again gives it back to its shortcut. */
    val unpinned: List<PinnedTimer> = emptyList(),
    val recents: List<RecentTimer> = emptyList(),
    val lastId: Long = 0,
    val boot: Int = 0,
    /** Wall time of the [boot] the timers' times are measured from. */
    val bootedAt: Long = 0,
    /** Those of the timers that ended, until the queue that publishes them has them. */
    val dueCues: List<CueJob> = emptyList(),
) {
    val cueNames: Set<String> get() = (timers.map { it.cue } + pinned.map { it.cue } + recents.map { it.cue }).mapNotNullTo(mutableSetOf()) { it?.name }

    /** The timer to show as ringing, the first that ended. */
    val ringing: Timer? get() = timers.filter { it.phase == TimerPhase.RINGING }.minByOrNull { it.endsAt }

    val finished: List<Timer> get() = timers.filter { it.phase == TimerPhase.FINISHED }

    fun pinnedOf(timer: Timer): PinnedTimer? = pinned.firstOrNull { it.id == timer.pinnedId }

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

    fun start(timer: RecentTimer, now: Long): TimerState = start(timer, pinned.firstOrNull { it.asRecent == timer }?.id, now)

    /** Starts a pinned timer as it is by now, or [orElse] if it is no longer pinned. */
    fun startPinned(id: String, orElse: RecentTimer, now: Long): TimerState {
        val timer = pinned.firstOrNull { it.id == id } ?: return start(orElse, now)
        return start(timer.asRecent, id, now)
    }

    private fun start(started: RecentTimer, pinnedId: String?, now: Long): TimerState {
        val timer = Timer(lastId + 1, started.duration, started.label, endsAt = now + started.duration, cue = started.cue, sound = started.sound, pinnedId = pinnedId)
        return copy(timers = listOf(timer) + timers, lastId = timer.id).withRecent(started)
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

    /** Also renames the pinned timer it was started from, unless others were too. */
    fun rename(id: Long, label: String): TimerState {
        val timer = timers.firstOrNull { it.id == id && it.label != label } ?: return this
        val old = timer.asRecent
        val new = old.copy(label = label)
        val renamed = change(id) { it.copy(label = label) }
        val others = timers - timer
        val source = pinnedOf(timer)
        return when {
            source != null && others.any { it.pinnedId == source.id } -> renamed.change(id) { it.copy(pinnedId = null) }.withRecent(new)
            source != null -> renamed.editPinned(source.id, source.asRecent.copy(label = label))
            others.any { it.asRecent == old } -> renamed.withRecent(new)
            else -> renamed.copy(recents = recents - old).withRecent(new)
        }
    }

    /** Pins a [recent] timer, unless one like it already is, with those started from it. */
    fun pin(recent: RecentTimer): TimerState {
        val existing = pinned.firstOrNull { it.asRecent == recent }
        val pin = existing ?: unpinned.firstOrNull { it.asRecent == recent } ?: PinnedTimer(UUID.randomUUID().toString(), recent)
        return copy(
            timers = timers.map { if (it.asRecent == recent && pinnedOf(it) == null) it.copy(pinnedId = pin.id) else it },
            pinned = if (existing == null) pinned + pin else pinned,
            unpinned = unpinned - pin,
            recents = recents - recent,
        )
    }

    fun unpin(id: String): TimerState {
        val timer = pinned.firstOrNull { it.id == id } ?: return this
        return copy(pinned = pinned - timer, unpinned = (listOf(timer) + unpinned).take(MAX_RECENTS)).withRecent(timer.asRecent)
    }

    /** The timers started from it stay as they are. */
    fun editPinned(id: String, new: RecentTimer): TimerState {
        if (pinned.none { it.id == id }) return this
        return copy(pinned = pinned.map { if (it.id == id) PinnedTimer(id, new) else it }, recents = recents - new)
    }

    /** Takes the ids in their new order. Pinned timers missing from it go to the end. */
    fun arrangePinned(order: List<String>): TimerState {
        val arranged = order.mapNotNull { id -> pinned.firstOrNull { it.id == id } }
        return copy(pinned = arranged + (pinned - arranged.toSet()))
    }

    fun replacePinned(pinned: List<PinnedTimer>): TimerState {
        val ids = pinned.mapTo(mutableSetOf()) { it.id }
        return copy(pinned = pinned, unpinned = unpinned.filterNot { it.id in ids }, recents = recents - pinned.map { it.asRecent }.toSet())
    }

    fun forget(recent: RecentTimer) = copy(recents = recents - recent)

    fun remove(id: Long) = copy(timers = timers.filterNot { it.id == id })

    /** Brings back a removed [timer] at its place, as if it had never stopped counting. */
    fun restore(timer: Timer) = copy(timers = (remove(timer.id).timers + timer).sortedByDescending { it.id })

    /** Replacing the app kills it for a few seconds, which delays a timer ringing or about to. */
    fun needsAppWithin(margin: Long, now: Long): Boolean =
        timers.any { it.phase == TimerPhase.RINGING || (it.phase == TimerPhase.RUNNING && it.endsAt - now < margin) }

    private fun change(id: Long, transform: (Timer) -> Timer) = copy(timers = timers.map { if (it.id == id) transform(it) else it })

    private fun withRecent(recent: RecentTimer) =
        if (pinned.any { it.asRecent == recent }) this else copy(recents = (listOf(recent) + (recents - recent)).take(MAX_RECENTS))

    companion object {
        const val MINUTE = 60_000L
        const val RING_LIMIT = 10 * MINUTE
        const val MAX_RECENTS = 8
        private const val CLOCK_JITTER = 1_000L
    }
}
