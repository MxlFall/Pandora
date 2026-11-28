package com.mxlfall.pandora

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val colors = darkColorScheme(
    primary = Color(0xFFE5D2B3),
    onPrimary = Color(0xFF29241F),
    secondary = Color(0xFFD5C5AD),
    background = Color(0xFF2D2722),
    onBackground = Color(0xFFF1E4D1),
    surface = Color(0xFF494036),
    onSurface = Color(0xFFF1E4D1),
    surfaceVariant = Color(0xFF40382F),
    onSurfaceVariant = Color(0xFFCEBFA8),
    outline = Color(0xFF716658),
    outlineVariant = Color(0xFF5B5146)
)

@Composable
internal fun PandoraTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
