package com.preludealarm.android.ui.editor

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.preludealarm.android.R
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.ui.formatDuration
import com.preludealarm.android.ui.formatSeconds

/** What an alarm does when it rings, if it does. */
@Composable
fun RingingSettings(alarm: Alarm, update: ((Alarm) -> Alarm) -> Unit) {
    if (!alarm.silent) {
        SoundItem(alarm, update)
        SwitchItem(Icons.Outlined.Vibration, stringResource(R.string.vibrate), stringResource(R.string.after_fade_in), alarm.vibrate) { vibrate -> update { it.copy(vibrate = vibrate) } }
        LengthItems(alarm, update)
        WakeUpCheckItem(alarm, update)
    }
    SwitchItem(Icons.Outlined.NotificationsOff, stringResource(R.string.silent), stringResource(R.string.silent_supporting), alarm.silent) { silent -> update { it.copy(silent = silent) } }
}

@Composable
private fun SoundItem(alarm: Alarm, update: ((Alarm) -> Alarm) -> Unit) {
    val context = LocalContext.current
    val ringtonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri = result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        if (uri == null || uri == Settings.System.DEFAULT_ALARM_ALERT_URI) {
            update { it.copy(soundUri = null, soundTitle = null) }
        } else {
            val title = RingtoneManager.getRingtone(context, uri)?.getTitle(context)
            update { it.copy(soundUri = uri.toString(), soundTitle = title) }
        }
    }
    val filePicker = rememberLauncherForActivityResult(OpenLocalDocument) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        update { it.copy(soundUri = uri.toString(), soundTitle = displayName(context, uri)) }
    }
    var soundMenu by rememberSaveable { mutableStateOf(false) }

    Box {
        ListItem(
            supportingContent = { Text(alarm.soundTitle ?: stringResource(R.string.default_alarm_sound)) },
            leadingContent = { Icon(Icons.Outlined.MusicNote, contentDescription = null) },
            modifier = Modifier.clickable { soundMenu = true },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        ) {
            Text(stringResource(R.string.sound))
        }
        // The menu opens from its parent's bounds: this empty one keeps it at the end of the row.
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp)) {
            DropdownMenu(expanded = soundMenu, onDismissRequest = { soundMenu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.default_alarm_sound)) }, leadingIcon = { Icon(Icons.Outlined.Alarm, contentDescription = null) }, onClick = {
                    soundMenu = false
                    update { it.copy(soundUri = null, soundTitle = null) }
                })
                DropdownMenuItem(text = { Text(stringResource(R.string.ringtone)) }, leadingIcon = { Icon(Icons.Outlined.NotificationsActive, contentDescription = null) }, onClick = {
                    soundMenu = false
                    ringtonePicker.launch(
                        Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, alarm.soundUri?.let(Uri::parse) ?: Settings.System.DEFAULT_ALARM_ALERT_URI),
                    )
                })
                DropdownMenuItem(text = { Text(stringResource(R.string.audio_file)) }, leadingIcon = { Icon(Icons.Outlined.AudioFile, contentDescription = null) }, onClick = {
                    soundMenu = false
                    filePicker.launch(arrayOf("audio/*"))
                })
            }
        }
    }
}

@Composable
private fun LengthItems(alarm: Alarm, update: ((Alarm) -> Alarm) -> Unit) {
    val context = LocalContext.current
    val off = stringResource(R.string.off)
    val minutes = stringResource(R.string.minutes_unit)
    val minutePresets = listOf(1, 5, 10, 15, 20, 30)
    ChoiceItems(
        listOf(
            Choice(
                icon = Icons.AutoMirrored.Outlined.VolumeUp,
                title = stringResource(R.string.fade_in),
                value = alarm.fadeInSeconds,
                presets = listOf(0, 10, 30, 60, 120, 300),
                format = { if (it == 0) off else formatSeconds(context, it) },
                onChange = { seconds -> update { it.copy(fadeInSeconds = seconds) } },
            ),
            Choice(
                icon = Icons.Outlined.Snooze,
                title = stringResource(R.string.snooze_length),
                value = alarm.snoozeMinutes,
                presets = minutePresets,
                format = { formatDuration(context, it) },
                unit = minutes,
                onChange = { length -> update { it.copy(snoozeMinutes = length) } },
            ),
            Choice(
                icon = Icons.Outlined.Timelapse,
                title = stringResource(R.string.ring_for),
                value = alarm.ringMinutes,
                presets = minutePresets,
                format = { formatDuration(context, it) },
                unit = minutes,
                supporting = stringResource(R.string.after_fade_in),
                onChange = { length -> update { it.copy(ringMinutes = length) } },
            ),
        ),
    )
}

@Composable
private fun WakeUpCheckItem(alarm: Alarm, update: ((Alarm) -> Alarm) -> Unit) {
    val context = LocalContext.current
    val off = stringResource(R.string.off)
    // On its own, since it has more options than the lengths, which may still fit as chips when it does not.
    ChoiceItems(
        listOf(
            Choice(
                icon = Icons.Outlined.WbSunny,
                title = stringResource(R.string.wake_up_check),
                value = alarm.wakeUpCheckMinutes,
                presets = listOf(0, 1, 5, 10, 15, 20, 30),
                format = { if (it == 0) off else formatDuration(context, it) },
                unit = stringResource(R.string.minutes_unit),
                supporting = stringResource(R.string.wake_up_check_supporting),
                onChange = { delay -> update { it.copy(wakeUpCheckMinutes = delay) } },
            ),
        ),
    )
}

@Composable
private fun SwitchItem(icon: ImageVector, title: String, supporting: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        supportingContent = supporting?.let { { Text(it) } },
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
        modifier = Modifier.clickable { onChange(!checked) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    ) {
        Text(title)
    }
}

/** Leaves out the files that must be downloaded, which cannot be counted on when the alarm rings. */
private object OpenLocalDocument : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent = super.createIntent(context, input).putExtra(Intent.EXTRA_LOCAL_ONLY, true)
}

private fun displayName(context: Context, uri: Uri): String? =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
