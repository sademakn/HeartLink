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
    primary = SapphirePrimaryDark,
    onPrimary = SapphireOnPrimaryDark,
    primaryContainer = SapphireContainerDark,
    onPrimaryContainer = SapphireOnContainerDark,
    secondary = AquaSecondaryDark,
    onSecondary = AquaOnSecondaryDark,
    secondaryContainer = AquaContainerDark,
    onSecondaryContainer = AquaOnContainerDark,
    tertiary = IndigoTertiaryDark,
    tertiaryContainer = IndigoContainerDark,
    background = MidnightCanvasDark,
    onBackground = MidnightInkDark,
    surface = MidnightSurfaceDark,
    onSurface = MidnightInkDark,
    surfaceContainerLowest = Color(0xFF050810),
    surfaceContainerLow = Color(0xFF0D1422),
    surfaceContainer = MidnightSurfaceDark,
    surfaceContainerHigh = MidnightSurfaceHighDark,
    surfaceContainerHighest = Color(0xFF2B3B5A),
    surfaceVariant = MidnightSurfaceHighDark,
    onSurfaceVariant = MidnightMutedDark,
    outline = MidnightOutlineDark,
    outlineVariant = MidnightOutlineSubtleDark,
    error = AlertRedDark,
    errorContainer = AlertContainerDark,
    onErrorContainer = AlertOnContainerDark
)

private val LightColorScheme = lightColorScheme(
    primary = SapphirePrimaryLight,
    onPrimary = SapphireOnPrimaryLight,
    primaryContainer = SapphireContainerLight,
    onPrimaryContainer = SapphireOnContainerLight,
    secondary = AquaSecondaryLight,
    onSecondary = AquaOnSecondaryLight,
    secondaryContainer = AquaContainerLight,
    onSecondaryContainer = AquaOnContainerLight,
    tertiary = IndigoTertiaryLight,
    tertiaryContainer = IndigoContainerLight,
    background = PorcelainCanvasLight,
    onBackground = PorcelainInkLight,
    surface = PorcelainSurfaceLight,
    onSurface = PorcelainInkLight,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F7FC),
    surfaceContainer = PorcelainSurfaceLight,
    surfaceContainerHigh = PorcelainSurfaceHighLight,
    surfaceContainerHighest = Color(0xFFC4D3E6),
    surfaceVariant = PorcelainSurfaceHighLight,
    onSurfaceVariant = PorcelainMutedLight,
    outline = PorcelainOutlineLight,
    outlineVariant = PorcelainOutlineSubtleLight,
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
