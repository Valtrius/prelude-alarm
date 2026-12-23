package com.preludealarm.android.ui

import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.preludealarm.android.R
import com.preludealarm.android.app
import com.preludealarm.android.update.InstallFailure
import com.preludealarm.android.update.UpdateStatus
import kotlinx.coroutines.launch

/** Offers the new version of the app, when there is one. */
@Composable
fun UpdateCard(includeSkipped: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val app = context.app
    val check by app.updater.check.collectAsStateWithLifecycle()
    val status by app.updater.status.collectAsStateWithLifecycle()
    val release = (if (includeSkipped) check.available else check.offered)?.takeIf { app.updater.enabled } ?: return

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
            Text(stringResource(R.string.update_available, release.version), style = MaterialTheme.typography.titleSmall)
            when (val current = status) {
                is UpdateStatus.Downloading -> Progress(downloadLabel(context, current), (current.received.toFloat() / current.total).coerceAtMost(1f))
                UpdateStatus.Installing -> Progress(stringResource(R.string.update_installing), null)
                else -> {
                    val alarmSoon = current == UpdateStatus.InstallFailed(InstallFailure.ALARM_SOON)
                    if (current is UpdateStatus.InstallFailed) {
                        Text(
                            stringResource(current.reason.message),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                        TextButton(
                            onClick = { openPage(context, release.notesUrl) },
                            colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
                        ) {
                            Text(stringResource(R.string.release_notes))
                        }
                        Button(onClick = { app.scope.launch { app.updater.install(release, force = alarmSoon) } }, enabled = !current.inProgress) {
                            Text(stringResource(if (alarmSoon) R.string.update_anyway else R.string.update))
                        }
                    }
                }
            }
        }
    }
}

/** Does nothing on a phone without a browser. */
fun openPage(context: Context, url: String) {
    val _ = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
}

@Composable
private fun downloadLabel(context: Context, download: UpdateStatus.Downloading): String {
    val received = Formatter.formatShortFileSize(context, download.received)
    val total = Formatter.formatShortFileSize(context, download.total)
    val speed = download.bytesPerSecond?.let { Formatter.formatShortFileSize(context, it) }
        ?: return stringResource(R.string.update_progress, received, total)
    return stringResource(R.string.update_progress_speed, received, total, speed)
}

@Composable
private fun Progress(label: String, progress: Float?) {
    Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
    Spacer(Modifier.height(12.dp))
    // The default track has the color of the card.
    val track = MaterialTheme.colorScheme.surface
    if (progress == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth(), trackColor = track)
    } else {
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), trackColor = track)
    }
    Spacer(Modifier.height(12.dp))
}
