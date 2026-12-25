package com.preludealarm.android.ui.editor

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.preludealarm.android.R

/** Chooses the sound at [uri], null for the default one. */
@Composable
fun SoundMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    uri: String?,
    defaultName: String,
    defaultIcon: ImageVector,
    /** Null when the phone's ringtones cannot offer it. */
    defaultUri: Uri?,
    onChoose: (uri: String?, title: String?) -> Unit,
) {
    val context = LocalContext.current
    val ringtonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val picked = result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        if (picked == null || picked == defaultUri) {
            onChoose(null, null)
        } else {
            onChoose(picked.toString(), RingtoneManager.getRingtone(context, picked)?.getTitle(context))
        }
    }
    val filePicker = rememberLauncherForActivityResult(OpenLocalDocument) { picked ->
        if (picked == null) return@rememberLauncherForActivityResult
        context.contentResolver.takePersistableUriPermission(picked, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        onChoose(picked.toString(), displayName(context, picked))
    }
    DropdownMenu(expanded, onDismiss) {
        DropdownMenuItem(text = { Text(defaultName) }, leadingIcon = { Icon(defaultIcon, contentDescription = null) }, onClick = {
            onDismiss()
            onChoose(null, null)
        })
        DropdownMenuItem(text = { Text(stringResource(R.string.ringtone)) }, leadingIcon = { Icon(Icons.Outlined.NotificationsActive, contentDescription = null) }, onClick = {
            onDismiss()
            ringtonePicker.launch(
                Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, defaultUri != null)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, uri?.let(Uri::parse) ?: defaultUri),
            )
        })
        DropdownMenuItem(text = { Text(stringResource(R.string.audio_file)) }, leadingIcon = { Icon(Icons.Outlined.AudioFile, contentDescription = null) }, onClick = {
            onDismiss()
            filePicker.launch(arrayOf("audio/*"))
        })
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
