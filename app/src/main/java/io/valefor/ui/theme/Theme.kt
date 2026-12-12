package io.valefor.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val scheme = darkColorScheme(
    primary = Vf.Jade,
    onPrimary = Vf.OnJade,
    primaryContainer = Vf.JadeDeep,
    onPrimaryContainer = Vf.JadeLight,
    secondary = Vf.Bronze,
    onSecondary = Color(0xFF2A1A05),
    background = Vf.Obsidian,
    onBackground = Vf.Text,
    surface = Vf.Lair,
    onSurface = Vf.Text,
    surfaceVariant = Vf.Cave,
    onSurfaceVariant = Vf.TextDim,
    surfaceContainerLowest = Vf.Obsidian,
    surfaceContainerLow = Vf.Lair,
    surfaceContainer = Vf.Lair,
    surfaceContainerHigh = Vf.Cave,
    surfaceContainerHighest = Vf.CaveHover,
    outline = Vf.Border,
    outlineVariant = Vf.Border,
    error = Vf.Danger,
    onError = Color(0xFF2B0808),
)

@Composable
fun ValeforTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = VfTypography, content = content)
}
