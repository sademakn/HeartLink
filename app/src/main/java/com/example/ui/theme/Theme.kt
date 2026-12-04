package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.core.model.AppThemeMode

private val DarkColorScheme = darkColorScheme(
    primary = CopperPrimaryDark,
    onPrimary = CopperOnPrimaryDark,
    primaryContainer = CopperContainerDark,
    onPrimaryContainer = CopperOnContainerDark,
    secondary = SageSecondaryDark,
    onSecondary = SageOnSecondaryDark,
    secondaryContainer = SageContainerDark,
    onSecondaryContainer = SageOnContainerDark,
    tertiary = SlateTertiaryDark,
    tertiaryContainer = SlateContainerDark,
    background = StudioCanvasDark,
    onBackground = StudioInkDark,
    surface = StudioSurfaceDark,
    onSurface = StudioInkDark,
    surfaceContainerLowest = Color(0xFF0B0D11),
    surfaceContainerLow = Color(0xFF14171D),
    surfaceContainer = StudioSurfaceDark,
    surfaceContainerHigh = StudioSurfaceHighDark,
    surfaceContainerHighest = Color(0xFF2B303C),
    surfaceVariant = StudioSurfaceHighDark,
    onSurfaceVariant = StudioMutedDark,
    outline = StudioOutlineDark,
    outlineVariant = StudioOutlineSubtleDark,
    error = AlertRedDark,
    errorContainer = AlertContainerDark,
    onErrorContainer = AlertOnContainerDark
)

private val LightColorScheme = lightColorScheme(
    primary = CopperPrimaryLight,
    onPrimary = CopperOnPrimaryLight,
    primaryContainer = CopperContainerLight,
    onPrimaryContainer = CopperOnContainerLight,
    secondary = SageSecondaryLight,
    onSecondary = SageOnSecondaryLight,
    secondaryContainer = SageContainerLight,
    onSecondaryContainer = SageOnContainerLight,
    tertiary = SlateTertiaryLight,
    tertiaryContainer = SlateContainerLight,
    background = LinenCanvasLight,
    onBackground = LinenInkLight,
    surface = LinenSurfaceLight,
    onSurface = LinenInkLight,
    surfaceContainerLowest = Color(0xFFF3F0EA),
    surfaceContainerLow = Color(0xFFFAF8F4),
    surfaceContainer = LinenSurfaceLight,
    surfaceContainerHigh = LinenSurfaceHighLight,
    surfaceContainerHighest = Color(0xFFE3DEC8),
    surfaceVariant = LinenSurfaceHighLight,
    onSurfaceVariant = LinenMutedLight,
    outline = LinenOutlineLight,
    outlineVariant = LinenOutlineSubtleLight,
    error = AlertRedLight,
    errorContainer = AlertContainerLight,
    onErrorContainer = AlertOnContainerLight
)

val HearthShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun HearthLinkTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
    }
    val colorScheme = if (isDark) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = HearthTypography,
        shapes = HearthShapes,
        content = content
    )
}
