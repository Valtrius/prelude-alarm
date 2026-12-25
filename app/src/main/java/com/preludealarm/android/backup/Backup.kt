package com.preludealarm.android.backup

import com.preludealarm.android.model.Activation
import com.preludealarm.android.model.ActivationsSerializer
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.LocalDateSerializer
import com.preludealarm.android.model.isValid
import com.preludealarm.android.schedule.AlarmSet
import com.preludealarm.android.settings.Settings
import com.preludealarm.android.timer.PinnedTimer
import com.preludealarm.android.timer.PinnedTimersSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate

/** What an export holds. The broker password stays out, since the file can end up anywhere. */
@Serializable
data class Backup(
    val exportedAt: Long,
    val alarms: List<Alarm>,
    val activations: List<Activation>,
    val pinnedTimers: List<PinnedTimer>,
    val settings: Settings,
    /** The resume date given to every repeating alarm at once. */
    @Serializable(with = LocalDateSerializer::class)
    val resumeOn: LocalDate? = null,
) {
    val alarmSet: AlarmSet get() = AlarmSet(alarms, activations, resumeOn)

    fun encode(): String = JSON.encodeToString(serializer(), copy(settings = settings.copy(password = "")))

    /** The settings to import over the [current] ones, whose password is kept if it is for the same broker and user. */
    fun settingsOver(current: Settings): Settings {
        val sameAccount = settings.broker.copy(password = "") == current.broker.copy(password = "")
        return settings.copy(password = if (sameAccount) current.password else "")
    }

    private val isValid: Boolean get() = alarms.all { it.isUsable() } &&
        pinnedTimers.all { it.duration > 0 && it.cue?.isValid != false } && pinnedTimers.distinctBy { it.id }.size == pinnedTimers.size

    companion object {
        private val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

        /** Null when [text] is not a backup, or was edited into one the app cannot use. */
        fun decode(text: String): Backup? = try {
            JSON.decodeFromString(ActivationsSerializer(PinnedTimersSerializer(serializer(), "pinnedTimers")), text).takeIf { it.isValid }
        } catch (_: IllegalArgumentException) {
            null
        }

        private fun Alarm.isUsable() = hour in 0..23 && minute in 0..59 && days.all { it in 1..7 } &&
            wakeUpCheckMinutes >= 0 && isValid()
    }
}
