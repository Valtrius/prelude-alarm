package com.preludealarm.android.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.preludealarm.android.R
import com.preludealarm.android.app
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.automirrored.outlined.VolumeDown
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector

class SetupStep(val icon: ImageVector, @StringRes val title: Int, @StringRes val reason: Int, @StringRes val action: Int, val run: () -> Unit)

/** What still keeps alarms, timers or cues from working reliably, or from being heard. */
// Distributed outside the Play Store; cues need to run while the phone sleeps.
@SuppressLint("BatteryLife")
@Composable
fun rememberSetupSteps(needsSound: Boolean, needsBroker: Boolean, needsBattery: Boolean, onSettings: () -> Unit): List<SetupStep> {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose { }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        refresh++
    }

    return remember(refresh, needsSound, needsBroker, needsBattery) {
        buildList {
            val notifications = context.getSystemService(NotificationManager::class.java)
            if (!notifications.areNotificationsEnabled()) {
                add(SetupStep(Icons.Outlined.Notifications, R.string.setup_notifications, R.string.setup_notifications_reason, R.string.allow) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                })
            }
            if (Build.VERSION.SDK_INT >= 34 && !notifications.canUseFullScreenIntent()) {
                add(SetupStep(Icons.Outlined.Fullscreen, R.string.setup_full_screen, R.string.setup_full_screen_reason, R.string.allow) {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri(context)))
                })
            }
            if (needsBattery && !context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)) {
                add(SetupStep(Icons.Outlined.BatteryAlert, R.string.setup_battery, R.string.setup_battery_reason, R.string.disable) {
                    context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri(context)))
                })
            }
            if (needsBroker && !context.app.settings.state.value.isConnectionConfigured) {
                add(SetupStep(Icons.Outlined.Dns, R.string.setup_broker, R.string.setup_broker_reason, R.string.set_up, onSettings))
            }
            if (needsSound) {
                val audio = context.getSystemService(AudioManager::class.java)
                if (blocksAlarms(notifications)) {
                    add(SetupStep(Icons.Outlined.DoNotDisturbOn, R.string.setup_do_not_disturb, R.string.setup_do_not_disturb_reason, R.string.allow) {
                        openDoNotDisturb(context)
                    })
                } else if (audio.getStreamVolume(AudioManager.STREAM_ALARM) * 4 <= audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)) {
                    add(SetupStep(Icons.AutoMirrored.Outlined.VolumeDown, R.string.setup_volume, R.string.setup_volume_reason, R.string.raise) {
                        audio.setStreamVolume(AudioManager.STREAM_ALARM, (audio.getStreamMaxVolume(AudioManager.STREAM_ALARM) + 1) / 2, AudioManager.FLAG_SHOW_UI)
                        refresh++
                    })
                }
            }
        }
    }
}

@Composable
fun SetupCard(steps: List<SetupStep>, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
            steps.forEach { step ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(step.icon, contentDescription = null)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(stringResource(step.title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(step.reason), style = MaterialTheme.typography.bodySmall)
                    }
                    FilledTonalButton(
                        onClick = step.run,
                        // The default one has the color of the card.
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                    ) { Text(stringResource(step.action)) }
                }
            }
        }
    }
}

private fun blocksAlarms(notifications: NotificationManager): Boolean = when (notifications.currentInterruptionFilter) {
    NotificationManager.INTERRUPTION_FILTER_NONE -> true
    NotificationManager.INTERRUPTION_FILTER_PRIORITY ->
        notifications.consolidatedNotificationPolicy.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS == 0
    else -> false
}

private fun openDoNotDisturb(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS))
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
    }
}

private fun packageUri(context: Context) = "package:${context.packageName}".toUri()
