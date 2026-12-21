package dev.benyamin.lethe.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

enum class ThemeMode { System, Light, Dark, Oled }

enum class FontMode { App, System }

fun ThemeMode.resolve(systemInDarkTheme: Boolean): ThemeMode = when (this) {
    ThemeMode.System -> if (systemInDarkTheme) ThemeMode.Dark else ThemeMode.Light
    ThemeMode.Light, ThemeMode.Dark, ThemeMode.Oled -> this
}

val LocalLetheColors = staticCompositionLocalOf { lightColors }
val LocalLetheTypography = staticCompositionLocalOf { LetheTypography }
val LocalLetheDark = staticCompositionLocalOf { false }

@Composable
fun LetheTheme(
    mode: ThemeMode = ThemeMode.System,
    accent: Accent = Accent.Blue,
    fontMode: FontMode = FontMode.App,
    glassEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val resolved = mode.resolve(isSystemInDarkTheme())
    val colors = letheColors(resolved, accent)
    val glass = glassFor(resolved, accent)
    val typography = if (fontMode == FontMode.System) LetheSystemTypography else LetheTypography

    val view = LocalView.current
    val dark = resolved != ThemeMode.Light
    DisposableEffect(view, dark) {
        val window = view.context.findActivity()?.window
        if (window != null) {
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
        onDispose {}
    }

    ProvideSubPixelSafeBringIntoView {
        CompositionLocalProvider(
            LocalLetheColors provides colors,
            LocalLetheGlass provides glass,
            LocalLetheTypography provides typography,
            LocalLetheDark provides dark,
            LocalGlassEnabled provides glassEnabled,
            LocalLetheSpacing provides LetheSpacing(),
        ) {
            MaterialTheme(
                colorScheme = colors.toMaterialColorScheme(dark = dark),
                typography = typography,
                shapes = LetheShapes,
                content = content,
            )
        }
    }
}

private fun LetheColors.toMaterialColorScheme(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        inversePrimary = inversePrimary,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = background,
        onBackground = onSurface,
        surface = background,
        onSurface = onSurface,
        surfaceVariant = surface3,
        onSurfaceVariant = textSecondary,
        surfaceTint = primary,
        outline = outline,
        outlineVariant = outlineVariant,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        inverseSurface = inverseSurface,
        inverseOnSurface = inverseOnSurface,
        scrim = scrim,
    )
}

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
