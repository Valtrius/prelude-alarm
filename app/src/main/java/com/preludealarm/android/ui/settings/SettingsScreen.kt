package com.preludealarm.android.ui.settings

import com.preludealarm.android.BuildConfig
import com.preludealarm.android.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.preludealarm.android.app
import com.preludealarm.android.delivery.SendFailure
import com.preludealarm.android.settings.KeypadKind
import com.preludealarm.android.settings.Settings
import com.preludealarm.android.settings.TimeEntry
import com.preludealarm.android.ui.HomeAssistantHelpDialog
import com.preludealarm.android.ui.UpdateCard
import com.preludealarm.android.ui.openPage
import com.preludealarm.android.update.UpdateChannel
import com.preludealarm.android.update.UpdateStatus
import com.preludealarm.android.update.Updater
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.vector.ImageVector

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val app = LocalContext.current.app
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val backup: BackupViewModel = viewModel { BackupViewModel(app) }
    val snackbar = remember { SnackbarHostState() }
    // Writes outlive the screen.
    fun update(transform: (Settings) -> Settings) {
        app.scope.launch { app.settings.update(transform) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionTitle(Icons.Outlined.TouchApp, stringResource(R.string.input))
            Choice(
                title = stringResource(R.string.time_entry),
                options = listOf(
                    Option(TimeEntry.DIAL, Icons.Outlined.Schedule, stringResource(R.string.dial)),
                    Option(TimeEntry.KEYPAD, Icons.Outlined.Dialpad, stringResource(R.string.keypad)),
                ),
                selected = settings.timeEntry,
                onSelect = { mode -> update { it.copy(timeEntry = mode) } },
            )
            Choice(
                title = stringResource(R.string.keypad),
                options = listOf(
                    Option(KeypadKind.APP, Icons.Outlined.Dialpad, stringResource(R.string.keypad_app)),
                    Option(KeypadKind.SYSTEM, Icons.Outlined.Keyboard, stringResource(R.string.keypad_system)),
                ),
                selected = settings.keypad,
                onSelect = { kind -> update { it.copy(keypad = kind) } },
            )

            key(backup.imports) { HomeAssistantSection(settings, ::update) }
            BackupSection(backup, snackbar)
            if (app.updater.enabled) UpdateSection(
                app.updater,
                onSwitch = { channel -> app.scope.launch { app.updater.switchTo(channel) } },
                onCheck = { app.scope.launch { app.updater.checkNow() } },
            )
        }
    }
}

@Composable
internal fun SectionTitle(icon: ImageVector, title: String, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        action()
    }
}

@Composable
private fun HomeAssistantSection(settings: Settings, update: ((Settings) -> Settings) -> Unit) {
    // Fields keep their own text so fast typing never waits for the disk.
    var host by rememberSaveable { mutableStateOf(settings.host) }
    var port by rememberSaveable { mutableStateOf(settings.port.toString()) }
    var username by rememberSaveable { mutableStateOf(settings.username) }
    val password = rememberTextFieldState(settings.password)
    var device by rememberSaveable { mutableStateOf(settings.device) }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var showHelp by rememberSaveable { mutableStateOf(false) }

    // Not as they are typed, which would announce the phone under every partial name.
    val app = LocalContext.current.app
    DisposableEffect(Unit) { onDispose { app.scope.launch { app.cueDelivery.announce() } } }

    SectionTitle(Icons.Outlined.Home, stringResource(R.string.home_assistant)) {
        IconButton(onClick = { showHelp = true }) {
            Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = stringResource(R.string.ha_help_title))
        }
    }
    Text(stringResource(R.string.mqtt_broker), style = MaterialTheme.typography.bodyLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = host,
            onValueChange = { value ->
                host = value.trim()
                update { it.copy(host = host) }
            },
            label = { Text(stringResource(R.string.address)) },
            leadingIcon = { Icon(Icons.Outlined.Dns, contentDescription = null) },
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
        leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth(),
    )
    LaunchedEffect(password) {
        snapshotFlow { password.text.toString() }.drop(1).collect { value -> update { it.copy(password = value) } }
    }
    OutlinedSecureTextField(
        state = password,
        label = { Text(stringResource(R.string.password)) },
        leadingIcon = { Icon(Icons.Outlined.Key, contentDescription = null) },
        textObfuscationMode = if (showPassword) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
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
        leadingIcon = { Icon(Icons.Outlined.Smartphone, contentDescription = null) },
        singleLine = true,
        isError = !deviceValid,
        supportingText = {
            Text(if (deviceValid) stringResource(R.string.topics_hint, device) else stringResource(R.string.name_rule))
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth(),
    )
    ConnectionTest(settings.copy(host = host, port = port.toIntOrNull() ?: 0, username = username, password = password.text.toString(), device = device))
    Text(
        stringResource(R.string.away_reminder),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (showHelp) HomeAssistantHelpDialog(onDismiss = { showHelp = false })
}

private sealed interface ConnectionStatus {
    data object Testing : ConnectionStatus
    data object Connected : ConnectionStatus
    data class Failed(val reason: SendFailure) : ConnectionStatus
}

/** Tests the connection of [settings] as typed. Changing it clears the result. */
@Composable
private fun ConnectionTest(settings: Settings) {
    val app = LocalContext.current.app
    val scope = rememberCoroutineScope()
    var status by remember(settings.broker, settings.device) { mutableStateOf<ConnectionStatus?>(null) }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val colors = MaterialTheme.colorScheme
        val (text, color) = when (val current = status) {
            ConnectionStatus.Testing -> stringResource(R.string.connecting) to colors.onSurfaceVariant
            ConnectionStatus.Connected -> stringResource(R.string.connected) to colors.primary
            is ConnectionStatus.Failed -> stringResource(R.string.not_connected, stringResource(current.reason.message)) to colors.error
            null -> "" to colors.onSurfaceVariant
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.weight(1f))
        OutlinedButton(
            onClick = {
                status = ConnectionStatus.Testing
                scope.launch {
                    val failure = app.cueDelivery.testConnection(settings)
                    status = failure?.let(ConnectionStatus::Failed) ?: ConnectionStatus.Connected
                    if (failure == null) app.scope.launch { app.cueDelivery.announce(again = true) }
                }
            },
            enabled = status != ConnectionStatus.Testing,
        ) { Text(stringResource(R.string.test_connection)) }
    }
}

private class Option<T>(val value: T, val icon: ImageVector, val label: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Choice(title: String, options: List<Option<T>>, selected: T, onSelect: (T) -> Unit, enabled: Boolean = true) {
    Text(title, style = MaterialTheme.typography.bodyLarge)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option.value == selected,
                onClick = { onSelect(option.value) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                icon = { Icon(option.icon, contentDescription = null, modifier = Modifier.size(SegmentedButtonDefaults.IconSize)) },
            ) { Text(option.label) }
        }
    }
}

@Composable
private fun UpdateSection(updater: Updater, onSwitch: (UpdateChannel) -> Job, onCheck: () -> Job) {
    val check by updater.check.collectAsStateWithLifecycle()
    val status by updater.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val card = remember { BringIntoViewRequester() }
    fun showUpdateAfter(search: Job) {
        scope.launch {
            search.join()
            if (updater.check.value.available == null) return@launch
            snapshotFlow { check.available }.first { it != null }
            // The card has no place until the next frame is laid out.
            repeat(2) { withFrameNanos { } }
            card.bringIntoView()
        }
    }

    SectionTitle(Icons.Outlined.SystemUpdate, stringResource(R.string.updates)) {
        val context = LocalContext.current
        IconButton(onClick = { openPage(context, Updater.RELEASES_PAGE) }) {
            Icon(Icons.AutoMirrored.Outlined.Article, contentDescription = stringResource(R.string.release_notes))
        }
    }
    Choice(
        title = stringResource(R.string.update_channel),
        options = listOf(
            Option(UpdateChannel.STABLE, Icons.Outlined.Verified, stringResource(R.string.channel_stable)),
            Option(UpdateChannel.BETA, Icons.Outlined.Science, stringResource(R.string.channel_beta)),
        ),
        selected = check.channel,
        onSelect = { showUpdateAfter(onSwitch(it)) },
        enabled = status !is UpdateStatus.Downloading && status != UpdateStatus.Installing,
    )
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
        OutlinedButton(onClick = { showUpdateAfter(onCheck()) }, enabled = !status.inProgress) { Text(stringResource(R.string.check_for_updates)) }
    }
    UpdateCard(includeSkipped = true, modifier = Modifier.bringIntoViewRequester(card))
}
