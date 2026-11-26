package com.mxlfall.pandora

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val colors = darkColorScheme(
    primary = Color(0xFFBAC8E4),
    onPrimary = Color(0xFF192335),
    background = Color(0xFF101114),
    onBackground = Color(0xFFF1F1F3),
    surface = Color(0xFF191B20),
    onSurface = Color(0xFFF1F1F3),
    surfaceVariant = Color(0xFF24262D),
    onSurfaceVariant = Color(0xFFD5D6DB)
)

@Composable
internal fun PandoraTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
