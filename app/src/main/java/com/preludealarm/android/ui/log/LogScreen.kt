package com.preludealarm.android.ui.log

import com.preludealarm.android.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.preludealarm.android.app
import com.preludealarm.android.log.Outcome
import com.preludealarm.android.ui.formatDateTime
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.WbSunny

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val entries by context.app.publishLog.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.publish_log)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } },
            )
        },
    ) { padding ->
        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.log_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())) {
            items(entries) { entry ->
                val (icon, label, color) = when (entry.outcome) {
                    Outcome.PUBLISHED -> Triple(Icons.Outlined.CheckCircle, stringResource(R.string.outcome_published), MaterialTheme.colorScheme.primary)
                    Outcome.DROPPED -> Triple(Icons.Outlined.ErrorOutline, stringResource(R.string.outcome_dropped), MaterialTheme.colorScheme.error)
                    Outcome.UP -> Triple(Icons.Outlined.WbSunny, stringResource(R.string.outcome_up), MaterialTheme.colorScheme.primary)
                    Outcome.UP_IN_HOME_ASSISTANT -> Triple(Icons.Outlined.WbSunny, stringResource(R.string.outcome_up_in_home_assistant), MaterialTheme.colorScheme.primary)
                    Outcome.NOT_UP -> Triple(Icons.Outlined.NotificationsActive, stringResource(R.string.outcome_not_up), MaterialTheme.colorScheme.error)
                    Outcome.TEST -> Triple(Icons.Outlined.Science, stringResource(R.string.outcome_test), MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ListItem(
                    supportingContent = {
                        Column {
                            Text(formatDateTime(context, entry.at))
                            entry.failure?.let { Text(stringResource(if (entry.outcome.isWakeUpCheck) R.string.home_assistant_unheard else R.string.not_sent, stringResource(it.message))) }
                        }
                    },
                    leadingContent = { Icon(icon, contentDescription = null, tint = color) },
                    trailingContent = { Text(label, style = MaterialTheme.typography.labelLarge, color = color) },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Text(if (entry.outcome.isWakeUpCheck) listOf(stringResource(R.string.wake_up_check), entry.topic).filter { it.isNotBlank() }.joinToString(" · ") else entry.topic)
                }
            }
        }
    }
}
