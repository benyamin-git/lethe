package dev.benyamin.lethe.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class ThemeMode { System, Light, Dark, Oled }

fun ThemeMode.resolve(systemInDarkTheme: Boolean): ThemeMode = when (this) {
    ThemeMode.System -> if (systemInDarkTheme) ThemeMode.Dark else ThemeMode.Light
    ThemeMode.Light, ThemeMode.Dark, ThemeMode.Oled -> this
}

val LocalLetheColors = staticCompositionLocalOf { lightColors }
val LocalLetheTypography = staticCompositionLocalOf { LetheTypography }

@Composable
fun LetheTheme(
    mode: ThemeMode = ThemeMode.System,
    content: @Composable () -> Unit,
) {
    val resolved = mode.resolve(isSystemInDarkTheme())
    val colors = when (resolved) {
        ThemeMode.Light -> lightColors
        ThemeMode.Dark -> darkColors
        ThemeMode.Oled -> oledColors
        ThemeMode.System -> lightColors
    }

    CompositionLocalProvider(
        LocalLetheColors provides colors,
        LocalLetheTypography provides LetheTypography,
        LocalLetheSpacing provides LetheSpacing(),
    ) {
        MaterialTheme(
            colorScheme = colors.toMaterialColorScheme(dark = resolved != ThemeMode.Light),
            typography = LetheTypography,
            shapes = LetheShapes,
            content = content,
        )
    }
}

private fun LetheColors.toMaterialColorScheme(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primarySurface,
        onPrimaryContainer = primary,
        inversePrimary = primaryLine,
        secondary = primary,
        onSecondary = onPrimary,
        secondaryContainer = primarySurface,
        onSecondaryContainer = onSurface,
        tertiary = profit,
        onTertiary = background,
        background = background,
        onBackground = onSurface,
        surface = surface1,
        onSurface = onSurface,
        surfaceVariant = surface3,
        onSurfaceVariant = textSecondary,
        surfaceTint = primary,
        outline = outline,
        outlineVariant = outlineVariant,
        error = loss,
        onError = background,
        errorContainer = loss.copy(alpha = 0.15f),
        onErrorContainer = loss,
        scrim = scrim,
    )
}
