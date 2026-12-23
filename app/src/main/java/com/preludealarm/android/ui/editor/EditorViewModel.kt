package com.preludealarm.android.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preludealarm.android.PreludeApp
import com.preludealarm.android.delivery.SendFailure
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.EarlyRing
import com.preludealarm.android.model.Occurrence
import com.preludealarm.android.model.Pause
import com.preludealarm.android.model.isValid
import com.preludealarm.android.model.newEarlyRing
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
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

/** What the user has yet to save: the alarm, and the pause they chose, if any. */
@Serializable
private data class Draft(val alarm: Alarm, val pause: Pause? = null)

class EditorViewModel(private val app: PreludeApp, alarmId: Long, private val savedState: SavedStateHandle) : ViewModel() {
    private val scheduler = app.scheduler
    private val original: Alarm = scheduler.state.value.alarm(alarmId) ?: Alarm(id = 0, hour = 7, minute = 0)

    /** Followed while editing, since another app may skip an occurrence meanwhile. */
    private var scheduled by mutableStateOf(scheduler.state.value)

    private val restored: Draft? = savedState.get<String>(DRAFT)?.let { JSON.decodeFromString<Draft>(it) }
    private var edited by mutableStateOf(restored ?: Draft(original))

    val draft: Alarm get() = edited.alarm

    /** Occurrences dated before this day are skipped. */
    val resumeOn: LocalDate? get() = edited.pause.let { if (it != null) it.resumeOn else scheduled.activation(draft.id)?.resumeOn }

    val isNew: Boolean get() = draft.id == 0L

    /** Kept here with the draft so that recreating the screen neither closes nor reopens a dialog. */
    var dialog by mutableStateOf<EditorDialog?>(if (isNew && restored == null) EditorDialog.Time else null)

    val isDirty: Boolean get() = edited != Draft(original)
    val canSave: Boolean get() = draft.isValid()

    /** Set once, since saving a new alarm twice would create two. */
    private var leaving = false

    init {
        viewModelScope.launch { scheduler.state.collect { scheduled = it } }
    }

    val timeEntry get() = app.settings.state.value.timeEntry
    val keypad get() = app.settings.state.value.keypad

    val device get() = app.settings.state.value.device

    /** Names used by cues of every alarm, so one Home Assistant action keeps one topic. */
    val knownCueNames: List<String>
        get() = scheduled.alarms.flatMap { it.cues }.map { it.name }.distinct().sorted()

    fun update(transform: (Alarm) -> Alarm) {
        edit(edited.copy(alarm = transform(draft)))
    }

    private fun edit(draft: Draft) {
        edited = draft
        savedState[DRAFT] = JSON.encodeToString(draft)
    }

    fun upsertCue(cue: Cue) = update { alarm ->
        val withId = if (cue.id == 0L) cue.copy(id = (alarm.cues.maxOfOrNull { it.id } ?: 0) + 1) else cue
        val cues = if (alarm.cues.any { it.id == withId.id }) alarm.cues.map { if (it.id == withId.id) withId else it } else alarm.cues + withId
        alarm.copy(cues = cues)
    }

    fun removeCue(cue: Cue) = update { it.copy(cues = it.cues - cue) }

    /** Returns the new early ring, or null if there is no room for one. */
    fun addEarlyRing(): EarlyRing? = draft.newEarlyRing()?.also { ring -> update { it.copy(earlyRings = it.earlyRings + ring) } }

    fun nextOccurrence(): Occurrence? = scheduler.planner().preview(scheduled, draft, scheduler.now(), edited.pause)

    /** The next occurrence if occurrences before [resumeOn] were skipped. */
    fun nextOccurrence(resumeOn: LocalDate?): Occurrence? = scheduler.planner().preview(scheduled, draft, scheduler.now(), Pause(resumeOn))

    /** True when saving puts the next occurrence past its occurrence start, so it would send no cue. */
    fun savingSkipsCues(): Boolean = draft.cues.isNotEmpty() && nextOccurrence()?.cuesEnabled == false

    /** The resume date that skips the next [count] occurrences. */
    fun resumeAfterSkipping(count: Int): LocalDate? =
        scheduler.planner().resumeAfterSkipping(scheduled, draft, count, scheduler.now())

    fun resumeOn(date: LocalDate?) = edit(edited.copy(pause = Pause(date).takeIf { date != scheduled.activation(draft.id)?.resumeOn }))

    /** Goes on with a new alarm made of the draft, leaving the edited alarm as it was saved. */
    fun duplicate() {
        edit(Draft(draft.copy(id = 0)))
        dialog = EditorDialog.Time
    }

    fun save(onSaved: (Long) -> Unit) {
        if (leaving) return
        leaving = true
        viewModelScope.launch {
            onSaved(scheduler.save(draft, edited.pause))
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

    private companion object {
        const val DRAFT = "draft"
        val JSON = Json { ignoreUnknownKeys = true }
    }
}
