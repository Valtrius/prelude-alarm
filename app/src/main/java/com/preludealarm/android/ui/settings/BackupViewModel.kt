package com.preludealarm.android.ui.settings

import android.media.RingtoneManager
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import com.preludealarm.android.PreludeApp
import com.preludealarm.android.R
import com.preludealarm.android.backup.Backup
import com.preludealarm.android.model.RingingOptions
import com.preludealarm.android.settings.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.IOException

enum class BackupResult(@StringRes val message: Int) {
    EXPORTED(R.string.exported),
    EXPORT_FAILED(R.string.export_failed),
    IMPORTED(R.string.imported),
    UNREADABLE(R.string.import_unreadable),
}

/** A backup ready to replace what the phone holds. */
class PendingImport(val backup: Backup, val settings: Settings, val soundsMissing: Boolean) {
    val passwordMissing: Boolean get() = settings.username.isNotEmpty() && settings.password.isEmpty()
}

class BackupViewModel(private val app: PreludeApp) : ViewModel() {
    var result by mutableStateOf<BackupResult?>(null)
        private set

    var pending by mutableStateOf<PendingImport?>(null)
        private set

    /** Changes with each import, to refresh what copied the settings. */
    var imports by mutableIntStateOf(0)
        private set

    // The app's scope lets the file or the import be complete even if the screen closes.
    fun export(file: Uri) = app.scope.launch(Dispatchers.IO) {
        result = null
        val state = app.scheduler.state.value
        val backup = Backup(System.currentTimeMillis(), state.alarms, state.activations, app.timers.state.value.pinned, app.settings.state.value, state.resumeOn)
        result = if (write(file, backup.encode())) BackupResult.EXPORTED else BackupResult.EXPORT_FAILED
    }

    fun read(file: Uri) = app.scope.launch(Dispatchers.IO) {
        result = null
        val backup = readText(file)?.let(Backup::decode)
        if (backup == null) {
            result = BackupResult.UNREADABLE
            return@launch
        }
        val alarms = backup.alarms.map { alarm ->
            alarm.with(playable(alarm.ringingOptions)).copy(earlyRings = alarm.earlyRings.map { it.copy(options = playable(it.options)) })
        }
        val pinnedTimers = backup.pinnedTimers.map { timer -> timer.copy(sound = timer.sound?.takeIf { isPlayable(it.uri, it.title) }) }
        val playable = backup.copy(alarms = alarms, pinnedTimers = pinnedTimers)
        pending = PendingImport(playable, backup.settingsOver(app.settings.state.value), soundsMissing = playable != backup)
    }

    fun clearResult() {
        result = null
    }

    fun cancelImport() {
        pending = null
    }

    fun confirmImport() {
        val import = pending ?: return
        pending = null
        app.scope.launch {
            app.settings.update { import.settings }
            app.timers.replacePinned(import.backup.pinnedTimers)
            app.scheduler.replaceAll(import.backup.alarmSet, import.backup.exportedAt)
            imports++
            result = BackupResult.IMPORTED
        }
    }

    private fun playable(options: RingingOptions): RingingOptions {
        val uri = options.soundUri ?: return options
        return if (isPlayable(uri, options.soundTitle)) options else options.copy(soundUri = null, soundTitle = null)
    }

    /** On another phone, the same address can be missing or lead to another sound. */
    private fun isPlayable(sound: String, title: String?): Boolean {
        val uri = sound.toUri()
        return app.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission } ||
            RingtoneManager.getRingtone(app, uri)?.getTitle(app) == title
    }

    private fun write(file: Uri, text: String): Boolean = try {
        val stream = app.contentResolver.openOutputStream(file, "wt") ?: throw IOException("No access to $file")
        stream.use { it.write(text.encodeToByteArray()) }
        true
    } catch (e: Exception) {
        Log.e("BackupViewModel", "Could not write $file", e)
        false
    }

    private fun readText(file: Uri): String? = try {
        app.contentResolver.openInputStream(file)?.use { it.readNBytes(MAX_SIZE).decodeToString() }
    } catch (e: Exception) {
        Log.e("BackupViewModel", "Could not read $file", e)
        null
    }

    private companion object {
        /** Far above any backup: a larger file is not one. */
        const val MAX_SIZE = 1 shl 20
    }
}
