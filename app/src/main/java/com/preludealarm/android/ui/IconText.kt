package com.preludealarm.android.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp

/** The content of a button: an icon and its label, which is cut rather than wrapping, or [shrinks] when it must be read whole. */
@Composable
fun IconText(icon: ImageVector, text: String, style: TextStyle = LocalTextStyle.current, iconSize: Dp = ButtonDefaults.IconSize, shrinks: Boolean = true) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(iconSize))
    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
    if (shrinks) {
        Text(text, style = style, maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize))
    } else {
        Text(text, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
