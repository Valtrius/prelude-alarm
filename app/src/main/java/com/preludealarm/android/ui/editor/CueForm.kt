package com.preludealarm.android.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.preludealarm.android.R
import com.preludealarm.android.delivery.SendFailure
import com.preludealarm.android.mqtt.cueTopic
import com.preludealarm.android.ui.AutomationDialog
import com.preludealarm.android.ui.formatDuration
import kotlinx.coroutines.launch

/** Edits a cue. [onDelete] is null for a new one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CueSheetFrame(canSave: Boolean, onDismiss: () -> Unit, onSave: () -> Unit, onDelete: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    val sheet = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    fun close(then: () -> Unit) {
        if (closing) return
        closing = true
        scope.launch { sheet.hide() }.invokeOnCompletion { then() }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
        Row(Modifier.fillMaxWidth().imePadding().padding(start = 12.dp, end = 24.dp, top = 8.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onDelete != null) TextButton(onClick = { close(onDelete) }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.weight(1f))
            Button(enabled = canSave, onClick = { close(onSave) }) { Text(stringResource(R.string.done)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CueNameField(name: String, onChange: (String) -> Unit, suggestions: List<String>, error: String?, device: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open && suggestions.isNotEmpty(), onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = name,
            onValueChange = { onChange(it.trim()); open = true },
            label = { Text(stringResource(R.string.name)) },
            singleLine = true,
            isError = error != null,
            supportingText = { Text(error ?: stringResource(R.string.topic_hint, cueTopic(device, name.ifEmpty { "…" }))) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
        )
        ExposedDropdownMenu(expanded = open && suggestions.isNotEmpty(), onDismissRequest = { open = false }) {
            suggestions.forEach { suggestion ->
                DropdownMenuItem(text = { Text(suggestion) }, onClick = { onChange(suggestion); open = false })
            }
        }
    }
}

private sealed interface TestStatus {
    data object Sending : TestStatus
    data object Sent : TestStatus
    data class Failed(val reason: SendFailure) : TestStatus
}

@Composable
fun CueActions(
    name: String,
    device: String,
    retryWindowMinutes: Int,
    enabled: Boolean,
    onRetry: (Int) -> Unit,
    onSendTest: ((SendFailure?) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    var test by remember(name) { mutableStateOf<TestStatus?>(null) }
    var showAutomation by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 8.dp)) {
        ActionItem(
            icon = Icons.AutoMirrored.Outlined.Send,
            title = stringResource(R.string.send_test),
            enabled = enabled && test != TestStatus.Sending,
            supporting = when (val status = test) {
                null -> null
                TestStatus.Sending -> stringResource(R.string.sending_test)
                TestStatus.Sent -> stringResource(R.string.sent)
                is TestStatus.Failed -> stringResource(R.string.not_sent, stringResource(status.reason.message))
            },
            supportingColor = if (test is TestStatus.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        ) {
            test = TestStatus.Sending
            onSendTest { failure -> test = failure?.let(TestStatus::Failed) ?: TestStatus.Sent }
        }
        ActionItem(Icons.Outlined.ContentCopy, stringResource(R.string.ha_automation), enabled) { showAutomation = true }
        MenuChoiceItem(
            Choice(
                icon = Icons.Outlined.Sync,
                title = stringResource(R.string.retry_window),
                value = retryWindowMinutes,
                presets = listOf(1, 5, 15, 30, 60, 120),
                format = { formatDuration(context, it) },
                onChange = onRetry,
            ),
        )
    }
    if (showAutomation) AutomationDialog(cueName = name, topic = cueTopic(device, name), onDismiss = { showAutomation = false })
}

@Composable
private fun ActionItem(
    icon: ImageVector,
    title: String,
    enabled: Boolean,
    supporting: String? = null,
    supportingColor: Color = Color.Unspecified,
    onClick: () -> Unit,
) {
    val content = MaterialTheme.colorScheme.onSurface.let { if (enabled) it else it.copy(alpha = 0.38f) }
    ListItem(
        supportingContent = supporting?.let { { Text(it, color = supportingColor) } },
        leadingContent = { Icon(icon, contentDescription = null) },
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent, headlineColor = content, leadingIconColor = content),
    ) {
        Text(title)
    }
}
