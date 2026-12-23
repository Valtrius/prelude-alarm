package com.preludealarm.android.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A number picked among presets. With a [unit], chips show bare numbers next to it, except for 0 which stands for none. */
class Choice(
    val icon: ImageVector,
    val title: String,
    val value: Int,
    presets: List<Int>,
    val format: (Int) -> String,
    val unit: String? = null,
    val supporting: String? = null,
    val onChange: (Int) -> Unit,
) {
    val options = if (value in presets) presets else (presets + value).sorted()

    fun chipLabel(option: Int) = if (unit == null || option == 0) format(option) else option.toString()
}

private val ChipSpacing = 6.dp
private val ChipPadding = 4.dp
private val MinChipWidth = 44.dp

/** Shows every option as a chip when all the choices have room for it, and opens menus otherwise. */
@Composable
fun ChoiceItems(choices: List<Choice>) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val rowWidth = maxWidth - 32.dp
        val chipsFit = with(LocalDensity.current) {
            choices.all { choice ->
                val chipWidth = (rowWidth - ChipSpacing * (choice.options.size - 1)) / choice.options.size
                val labelWidth = choice.options.maxOf { measurer.measure(choice.chipLabel(it), style, maxLines = 1).size.width }.toDp()
                chipWidth >= maxOf(labelWidth + ChipPadding * 2, MinChipWidth)
            }
        }
        Column {
            choices.forEach { if (chipsFit) ChipsChoiceItem(it) else MenuChoiceItem(it) }
        }
    }
}

@Composable
private fun ChipsChoiceItem(choice: Choice) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChipsHeader(choice.icon, choice.title, choice.supporting, choice.unit)
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(ChipSpacing)) {
            choice.options.forEach { option ->
                ChoiceChip(
                    label = choice.chipLabel(option),
                    description = choice.format(option),
                    selected = option == choice.value,
                    onClick = { choice.onChange(option) },
                    container = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
fun ChipsHeader(icon: ImageVector, title: String, supporting: String? = null, unit: String? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (supporting != null) {
                Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (unit != null) {
            Text(unit, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One of several options, which reads as [description] when its label is not enough. */
@Composable
fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit, container: Color, modifier: Modifier = Modifier, description: String = label, enabled: Boolean = true) {
    val style = MaterialTheme.typography.labelLarge
    Surface(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        color = if (selected) MaterialTheme.colorScheme.primary else container,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f),
        modifier = modifier.heightIn(min = 40.dp).semantics {
            role = Role.RadioButton
            contentDescription = description
        },
    ) {
        Box(Modifier.padding(horizontal = ChipPadding), contentAlignment = Alignment.Center) {
            Text(label, style = style, maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = style.fontSize))
        }
    }
}

@Composable
fun MenuChoiceItem(choice: Choice) {
    var open by rememberSaveable { mutableStateOf(false) }
    ListItem(
        supportingContent = choice.supporting?.let { { Text(it) } },
        leadingContent = { Icon(choice.icon, contentDescription = null) },
        trailingContent = {
            Box {
                Text(choice.format(choice.value), style = MaterialTheme.typography.bodyLarge)
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    choice.options.forEach { option ->
                        val selected = option == choice.value
                        DropdownMenuItem(
                            text = { Text(choice.format(option)) },
                            leadingIcon = { if (selected) Icon(Icons.Filled.Check, contentDescription = null) else Spacer(Modifier.size(24.dp)) },
                            onClick = { choice.onChange(option); open = false },
                            modifier = Modifier.semantics { this.selected = selected },
                        )
                    }
                }
            }
        },
        modifier = Modifier.clickable { open = true },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    ) {
        Text(choice.title)
    }
}
