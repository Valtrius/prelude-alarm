package com.preludealarm.android.ui.settings

import com.preludealarm.android.BuildConfig
import com.preludealarm.android.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.preludealarm.android.app
import com.preludealarm.android.settings.KeypadKind
import com.preludealarm.android.settings.Settings
import com.preludealarm.android.settings.TimeEntry
import com.preludealarm.android.ui.HomeAssistantHelpDialog
import com.preludealarm.android.ui.UpdateCard
import com.preludealarm.android.update.UpdateStatus
import com.preludealarm.android.update.Updater
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val app = LocalContext.current.app
    val settings by app.settings.state.collectAsStateWithLifecycle()
    // Writes outlive the screen, and fields keep their own text so fast typing never waits for the disk.
    fun update(transform: (Settings) -> Settings) {
        app.scope.launch { app.settings.update(transform) }
    }
    var host by rememberSaveable { mutableStateOf(settings.host) }
    var port by rememberSaveable { mutableStateOf(settings.port.toString()) }
    var username by rememberSaveable { mutableStateOf(settings.username) }
    var password by rememberSaveable { mutableStateOf(settings.password) }
    var device by rememberSaveable { mutableStateOf(settings.device) }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var showHelp by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } },
                actions = {
                    IconButton(onClick = { showHelp = true }) {
                        Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = stringResource(R.string.ha_help_title))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.mqtt_broker), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { value ->
                        host = value.trim()
                        update { it.copy(host = host) }
                    },
                    label = { Text(stringResource(R.string.address)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = { value ->
                        port = value.filter(Char::isDigit).take(5)
                        port.toIntOrNull()?.let { number -> update { it.copy(port = number) } }
                    },
                    label = { Text(stringResource(R.string.port)) },
                    singleLine = true,
                    isError = port.toIntOrNull() !in 1..65535,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(0.45f),
                )
            }
            OutlinedTextField(
                value = username,
                onValueChange = { value ->
                    username = value
                    update { it.copy(username = value) }
                },
                label = { Text(stringResource(R.string.username)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password,
                onValueChange = { value ->
                    password = value
                    update { it.copy(password = value) }
                },
                label = { Text(stringResource(R.string.password)) },
                singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = stringResource(if (showPassword) R.string.hide_password else R.string.show_password),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            val deviceValid = Settings.isValidDevice(device)
            OutlinedTextField(
                value = device,
                onValueChange = { value ->
                    device = value.trim()
                    update { it.copy(device = device) }
                },
                label = { Text(stringResource(R.string.device_name)) },
                singleLine = true,
                isError = !deviceValid,
                supportingText = {
                    Text(if (deviceValid) stringResource(R.string.topics_hint, device) else stringResource(R.string.name_rule))
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(R.string.away_reminder),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            ChoiceSection(
                title = stringResource(R.string.time_entry),
                options = listOf(TimeEntry.DIAL to stringResource(R.string.dial), TimeEntry.KEYPAD to stringResource(R.string.keypad)),
                selected = settings.timeEntry,
                onSelect = { mode -> update { it.copy(timeEntry = mode) } },
            )
            ChoiceSection(
                title = stringResource(R.string.keypad),
                options = listOf(KeypadKind.APP to stringResource(R.string.keypad_app), KeypadKind.SYSTEM to stringResource(R.string.keypad_system)),
                selected = settings.keypad,
                onSelect = { kind -> update { it.copy(keypad = kind) } },
            )

            if (app.updater.enabled) UpdateSection(app.updater, onCheck = { app.scope.launch { app.updater.checkNow() } })
        }
    }
    if (showHelp) HomeAssistantHelpDialog(onDismiss = { showHelp = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> ChoiceSection(title: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp))
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (option, label) ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(label) }
        }
    }
}

@Composable
private fun UpdateSection(updater: Updater, onCheck: () -> Unit) {
    val check by updater.check.collectAsStateWithLifecycle()
    val status by updater.status.collectAsStateWithLifecycle()

    Text(stringResource(R.string.updates), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyLarge)
            val result = when {
                status == UpdateStatus.Checking -> R.string.update_checking
                status == UpdateStatus.CheckFailed -> R.string.update_check_failed
                check.latest != null && check.available == null -> R.string.up_to_date
                else -> null
            }
            if (result != null) {
                Text(
                    stringResource(result),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status == UpdateStatus.CheckFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        OutlinedButton(onClick = onCheck, enabled = !status.inProgress) { Text(stringResource(R.string.check_for_updates)) }
    }
    UpdateCard(includeSkipped = true)
}
