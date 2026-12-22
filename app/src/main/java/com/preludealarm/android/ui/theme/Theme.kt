package com.preludealarm.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Coral = Color(0xFFFF5A4E)
val Cream = Color(0xFFFFF5EC)

private val Light = lightColorScheme(
    primary = Color(0xFFC8372D),
    onPrimary = Color.White,
    primaryContainer = Coral,
    onPrimaryContainer = Color(0xFF3A0703),
    secondary = Color(0xFF775651),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDCD6),
    onSecondaryContainer = Color(0xFF3A0703),
    background = Cream,
    onBackground = Color(0xFF261816),
    surface = Cream,
    onSurface = Color(0xFF261816),
    surfaceVariant = Color(0xFFF7E3DA),
    onSurfaceVariant = Color(0xFF5B4440),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFFBF7),
    surfaceContainer = Color(0xFFFCEFE7),
    surfaceContainerHigh = Color(0xFFF8E8DF),
    surfaceContainerHighest = Color(0xFFF3E1D8),
    outline = Color(0xFF8F726D),
    outlineVariant = Color(0xFFE2C8C1),
    inverseSurface = Color(0xFF3C2D2A),
    inverseOnSurface = Color(0xFFFFEDE8),
    inversePrimary = Color(0xFFFF8A7F),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFF8A7F),
    onPrimary = Color(0xFF5E0F09),
    primaryContainer = Coral,
    onPrimaryContainer = Color(0xFF2B0402),
    secondary = Color(0xFFE7BDB6),
    onSecondary = Color(0xFF442925),
    secondaryContainer = Color(0xFF5B2A24),
    onSecondaryContainer = Color(0xFFFFDCD6),
    background = Color(0xFF1C1513),
    onBackground = Color(0xFFF3DED9),
    surface = Color(0xFF1C1513),
    onSurface = Color(0xFFF3DED9),
    surfaceVariant = Color(0xFF3A2C29),
    onSurfaceVariant = Color(0xFFD9C1BB),
    surfaceContainerLowest = Color(0xFF16100E),
    surfaceContainerLow = Color(0xFF241C1A),
    surfaceContainer = Color(0xFF29201E),
    surfaceContainerHigh = Color(0xFF332A27),
    surfaceContainerHighest = Color(0xFF3E3431),
    outline = Color(0xFFA38B86),
    outlineVariant = Color(0xFF53433F),
    inverseSurface = Color(0xFFF3DED9),
    inverseOnSurface = Color(0xFF3C2D2A),
    inversePrimary = Color(0xFFB32A21),
)

@Composable
fun PreludeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
