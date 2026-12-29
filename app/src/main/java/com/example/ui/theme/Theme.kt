package com.example.ui.theme

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val TacticalColorScheme = darkColorScheme(
    primary = AmberGold,
    onPrimary = TacticalBlack,
    primaryContainer = AmberDim,
    onPrimaryContainer = AmberGlow,
    secondary = TacticalCyan,
    onSecondary = TacticalBlack,
    secondaryContainer = TacticalSlate,
    onSecondaryContainer = TextPrimary,
    tertiary = OliveDrab,
    onTertiary = TacticalBlack,
    background = TacticalBlack,
    onBackground = TextPrimary,
    surface = TacticalObsidian,
    onSurface = TextPrimary,
    surfaceVariant = TacticalSlate,
    onSurfaceVariant = TextSecondary,
    surfaceContainerHigh = TacticalSurfaceHigh,
    outline = TacticalBorder,
    outlineVariant = TacticalBorder.copy(alpha = 0.5f),
    error = HostileCrimson,
    onError = TextPrimary
)

val TacticalShapes = Shapes(
    extraSmall = CutCornerShape(2.dp),
    small = CutCornerShape(4.dp),
    medium = CutCornerShape(6.dp),
    large = CutCornerShape(8.dp),
    extraLarge = CutCornerShape(12.dp)
)

@Composable
fun IronVeilTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TacticalColorScheme,
        typography = Typography,
        shapes = TacticalShapes,
        content = content
    )
}
