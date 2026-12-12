package dev.benyamin.lethe.ui.theme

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
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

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
    fontMode: FontMode = FontMode.App,
    glassEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val resolved = mode.resolve(isSystemInDarkTheme())
    val colors = when (resolved) {
        ThemeMode.Light -> lightColors
        ThemeMode.Dark -> darkColors
        ThemeMode.Oled -> oledColors
        ThemeMode.System -> lightColors
    }
    val typography = if (fontMode == FontMode.System) LetheSystemTypography else LetheTypography

    val view = LocalView.current
    val useDarkIcons = resolved == ThemeMode.Light
    DisposableEffect(view, useDarkIcons) {
        val window = view.context.findActivity()?.window
        if (window != null) {
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = useDarkIcons
                isAppearanceLightNavigationBars = useDarkIcons
            }
        }
        onDispose {}
    }

    ProvideSubPixelSafeBringIntoView {
        CompositionLocalProvider(
            LocalLetheColors provides colors,
            LocalLetheTypography provides typography,
            LocalLetheDark provides (resolved != ThemeMode.Light),
            LocalGlassEnabled provides glassEnabled,
            LocalLetheSpacing provides LetheSpacing(),
        ) {
            MaterialTheme(
                colorScheme = colors.toMaterialColorScheme(dark = resolved != ThemeMode.Light),
                typography = typography,
                shapes = LetheShapes,
                content = content,
            )
        }
    }
}

private fun LetheColors.toMaterialColorScheme(dark: Boolean): ColorScheme {    val base = if (dark) darkColorScheme() else lightColorScheme()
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

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
