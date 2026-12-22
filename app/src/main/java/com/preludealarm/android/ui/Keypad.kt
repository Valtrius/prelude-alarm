package com.preludealarm.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.preludealarm.android.R

private val KeyRows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("00", "0", null))

/** The app's own keypad. Its keys share the height it is given. */
@Composable
fun Keypad(onType: (String) -> Unit, onBackspace: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        KeyRows.forEach { row ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { key ->
                    Surface(
                        onClick = { if (key == null) onBackspace() else onType(key) },
                        shape = CircleShape,
                        color = if (key == null) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (key == null) {
                                Icon(Icons.AutoMirrored.Outlined.Backspace, contentDescription = stringResource(R.string.backspace))
                            } else {
                                Text(key, fontSize = 28.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Takes digits from the system keyboard, so its layout stays the one the user knows, and shows them as [display].
 * [onEdit] gets the text after each edit, and returns the digits to keep.
 */
@Composable
fun SystemKeypadField(digits: String, onEdit: (String) -> String, onDone: () -> Unit, modifier: Modifier = Modifier, display: @Composable () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val field = rememberTextFieldState(digits)
    // The cursor is invisible, so a tap must not move it.
    val settled = field.text.contentEquals(digits) && field.selection == TextRange(digits.length)
    SideEffect { if (!settled) field.setTextAndPlaceCursorAtEnd(digits) }
    BasicTextField(
        state = field,
        inputTransformation = {
            replace(0, length, onEdit(asCharSequence().toString()))
            placeCursorAtEnd()
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done, autoCorrectEnabled = false),
        onKeyboardAction = { onDone() },
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(Color.Transparent),
        modifier = modifier.focusRequester(focus),
        decorator = { innerField ->
            // The field itself is kept invisible.
            Box(contentAlignment = Alignment.Center) {
                display()
                Box(Modifier.width(0.dp)) { innerField() }
            }
        },
    )
}
