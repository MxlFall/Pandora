package com.mxlfall.pandora
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun PandoraTheme(content: @Composable () -> Unit) {
    val context=LocalContext.current
    val p=PandoraPalettes.get(context)
    val base=if(PandoraPalettes.key(context)=="light")lightColorScheme() else darkColorScheme()
    val colors=base.copy(primary=Color(p.ink),onPrimary=Color(p.background),
        secondary=Color(p.accent),onSecondary=Color(p.background),
        background=Color(p.background),onBackground=Color(p.ink),
        surface=Color(p.card),onSurface=Color(p.ink),
        surfaceVariant=Color(p.surface),onSurfaceVariant=Color(p.muted),
        outline=Color(p.line),outlineVariant=Color(p.line),
        primaryContainer=Color(p.surface),onPrimaryContainer=Color(p.ink),
        secondaryContainer=Color(p.surface),onSecondaryContainer=Color(p.ink))
    MaterialTheme(colorScheme=colors,content=content)
}
