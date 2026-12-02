package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = HearthAmberDark,
    onPrimary = HearthOnAmberDark,
    primaryContainer = HearthAmberContainerDark,
    onPrimaryContainer = HearthOnAmberContainerDark,
    secondary = SageTealDark,
    onSecondary = HearthOnTealDark,
    secondaryContainer = SageTealContainerDark,
    onSecondaryContainer = HearthOnTealContainerDark,
    tertiary = DuskIndigoDark,
    tertiaryContainer = DuskContainerDark,
    background = ObsidianBg,
    onBackground = MoonlightInk,
    surface = ObsidianSurface,
    onSurface = MoonlightInk,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = MoonlightMuted
)

private val LightColorScheme = lightColorScheme(
    primary = HearthAmberLight,
    onPrimary = HearthOnAmberLight,
    primaryContainer = HearthAmberContainerLight,
    onPrimaryContainer = HearthOnAmberContainerLight,
    secondary = SageTealLight,
    onSecondary = HearthOnTealLight,
    secondaryContainer = SageTealContainerLight,
    onSecondaryContainer = HearthOnTealContainerLight,
    tertiary = DuskIndigoLight,
    tertiaryContainer = DuskContainerLight,
    background = WarmAlabaster,
    onBackground = WarmInk,
    surface = WarmAlabaster,
    onSurface = WarmInk,
    surfaceVariant = WarmSurfaceVariantLight,
    onSurfaceVariant = WarmMutedInk
)

val HearthShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun HearthLinkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = HearthTypography,
        shapes = HearthShapes,
        content = content
    )
}
