package com.preludealarm.android.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preludealarm.android.PreludeApp
import com.preludealarm.android.delivery.SendFailure
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.EarlyRing
import com.preludealarm.android.model.Occurrence
import com.preludealarm.android.model.isValid
import com.preludealarm.android.model.newEarlyRing
import kotlinx.coroutines.launch
import java.time.LocalDate

sealed interface EditorDialog {
    data object Time : EditorDialog
    data object Label : EditorDialog
    data object Discard : EditorDialog
    data object Delete : EditorDialog
    data object CuesSkipped : EditorDialog
    data object SkipSeveral : EditorDialog
    data object SkipUntil : EditorDialog
    data class EditCue(val cue: Cue?) : EditorDialog
}

class EditorViewModel(private val app: PreludeApp, alarmId: Long) : ViewModel() {
    private val scheduler = app.scheduler
    private val original: Alarm = scheduler.state.value.alarm(alarmId) ?: Alarm(id = 0, hour = 7, minute = 0)

    var draft by mutableStateOf(original)
        private set

    val isNew: Boolean get() = draft.id == 0L

    /** Kept here with the draft so that recreating the screen neither closes nor reopens a dialog. */
    var dialog by mutableStateOf<EditorDialog?>(if (isNew) EditorDialog.Time else null)

    val isDirty: Boolean get() = draft != original
    val canSave: Boolean get() = draft.isValid()

    /** Set once, since saving a new alarm twice would create two. */
    private var leaving = false

    /** Saving an alarm also enables it. */
    private val toSave: Alarm get() = draft.copy(enabled = true)

    val timeEntry get() = app.settings.state.value.timeEntry
    val keypad get() = app.settings.state.value.keypad

    val device get() = app.settings.state.value.device

    /** Names used by cues of every alarm, so one Home Assistant action keeps one topic. */
    val knownCueNames: List<String>
        get() = scheduler.state.value.alarms.flatMap { it.cues }.map { it.name }.distinct().sorted()

    fun update(transform: (Alarm) -> Alarm) {
        draft = transform(draft)
    }

    fun upsertCue(cue: Cue) = update { alarm ->
        val withId = if (cue.id == 0L) cue.copy(id = (alarm.cues.maxOfOrNull { it.id } ?: 0) + 1) else cue
        val cues = if (alarm.cues.any { it.id == withId.id }) alarm.cues.map { if (it.id == withId.id) withId else it } else alarm.cues + withId
        alarm.copy(cues = cues)
    }

    fun removeCue(cue: Cue) = update { it.copy(cues = it.cues - cue) }

    /** Returns the new early ring, or null if there is no room for one. */
    fun addEarlyRing(): EarlyRing? = draft.newEarlyRing()?.also { ring -> update { it.copy(earlyRings = it.earlyRings + ring) } }

    fun nextOccurrence(): Occurrence? = scheduler.planner().preview(toSave, scheduler.now())

    /** The next occurrence if occurrences before [resumeOn] were skipped. */
    fun nextOccurrence(resumeOn: LocalDate?): Occurrence? = scheduler.planner().preview(toSave.copy(resumeOn = resumeOn), scheduler.now())

    /** True when saving puts the next occurrence past its occurrence start, so it would send no cue. */
    fun savingSkipsCues(): Boolean = toSave.cues.isNotEmpty() && nextOccurrence()?.cuesEnabled == false

    /** The resume date that skips the next [count] occurrences. */
    fun resumeAfterSkipping(count: Int): LocalDate? =
        scheduler.planner().resumeAfterSkipping(toSave.copy(resumeOn = null), count, scheduler.now())

    fun resumeOn(date: LocalDate?) = update { it.copy(resumeOn = date) }

    /** Goes on with a new alarm made of the draft, leaving the edited alarm as it was saved. */
    fun duplicate() {
        update { it.copy(id = 0, resumeOn = null, dismissedEarly = null) }
        dialog = EditorDialog.Time
    }

    fun save(onSaved: (Long) -> Unit) {
        if (leaving) return
        leaving = true
        viewModelScope.launch {
            onSaved(scheduler.save(toSave))
        }
    }

    fun delete(onDeleted: () -> Unit) {
        if (leaving) return
        leaving = true
        viewModelScope.launch {
            if (!isNew) scheduler.delete(listOf(original.id))
            onDeleted()
        }
    }

    fun sendTest(cue: Cue, onResult: (SendFailure?) -> Unit) {
        viewModelScope.launch { onResult(app.cueDelivery.sendTest(draft.label, cue.name)) }
    }
}
