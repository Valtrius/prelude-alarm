package com.preludealarm.android.schedule

import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.ChangedTime
import com.preludealarm.android.model.Occurrence
import com.preludealarm.android.model.Pause
import com.preludealarm.android.model.SchedulerState
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.LocalTime

/** What the user has yet to save of an alarm. A null [pause] or [changedTimes] is left as it is by then, since another app may change it meanwhile. */
@Serializable
data class AlarmEdit(val alarm: Alarm, val pause: Pause? = null, val changedTimes: List<ChangedTime>? = null)

/** What an [edit] leads to if it is saved [now], and the edits that change its next occurrences. */
class EditPreview(private val planner: Planner, private val state: SchedulerState, private val edit: AlarmEdit, private val now: Long) {
    private val alarm = edit.alarm
    private val saved = state.activation(alarm.id)
    private val changedTimes = edit.changedTimes ?: saved?.changedTimes.orEmpty()

    val next: Occurrence? by lazy { nextOf(edit) }

    /** Occurrences dated before this day are skipped. */
    val resumeOn: LocalDate? = if (edit.pause != null) edit.pause.resumeOn else saved?.resumeOn

    /** The time of the next occurrence if it is not the usual one. */
    val changedTime: LocalTime?
        get() = next?.let { next -> changedTimes.firstOrNull { it.date == next.date }?.time }?.takeIf { alarm.repeats && it != alarm.time }

    /** True when the next occurrence would be past its occurrence start, so it would send no cue. */
    val skipsCues: Boolean get() = alarm.cues.isNotEmpty() && next?.cuesEnabled == false

    /** The first day an alarm that rings once can be for. */
    val earliestDate: LocalDate? get() = nextOf(edit.copy(alarm = alarm.copy(date = null)))?.date

    fun nextIfDated(date: LocalDate): Occurrence? = nextOf(edit.copy(alarm = alarm.copy(date = date)))

    fun nextIfPaused(resumeOn: LocalDate?): Occurrence? = nextOf(edit.copy(pause = Pause(resumeOn)))

    /** The resume date that skips the next [count] occurrences, whatever the current pause. */
    fun resumeAfterSkipping(count: Int): LocalDate? = planner.resumeAfterSkipping(state, edit, count, now)

    fun withPause(resumeOn: LocalDate?): AlarmEdit = edit.copy(pause = Pause(resumeOn).takeIf { resumeOn != saved?.resumeOn })

    /** Makes the next occurrence ring at another [time], or at the usual one. */
    fun withNextAt(time: LocalTime): AlarmEdit {
        val date = next?.date ?: return edit
        val times = changedTimes.filter { it.date != date } + listOfNotNull(ChangedTime(date, time).takeIf { time != alarm.time })
        return edit.copy(changedTimes = times.takeIf { it != saved?.changedTimes.orEmpty() })
    }

    /** False for a time already past, at which the next occurrence would not ring. */
    fun canRingNextAt(time: LocalTime): Boolean = next?.let { nextOf(withNextAt(time))?.date == it.date } == true

    private fun nextOf(edit: AlarmEdit): Occurrence? = planner.preview(state, edit, now)
}
