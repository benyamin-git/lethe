package dev.benyamin.lethe.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeTest {

    @Test
    fun lightPaletteMatchesTheHouseStyle() {
        assertEquals(Color(0xFFFCFCFC), lightColors.background)
        assertEquals(Color(0xFFFFFFFF), lightColors.surface1)
        assertEquals(Color(0xFF35639C), lightColors.primary)
        assertEquals(Color(0xFFFFFFFF), lightColors.onPrimary)
        assertEquals(Color(0xFFD4E6FD), lightColors.primaryContainer)
        assertEquals(Color(0xFF5F5F5F), lightColors.textSecondary)
        assertEquals(Color(0xFFB3261E), lightColors.error)
        assertEquals(Color(0xFF0D7532), lightColors.profit)
        assertEquals(Color(0xFFC81E1E), lightColors.loss)
        assertEquals(Color.Black, lightColors.scrim)
    }

    @Test
    fun darkPaletteMatchesTheHouseStyle() {
        assertEquals(Color(0xFF141414), darkColors.background)
        assertEquals(Color(0xFF171717), darkColors.surface1)
        assertEquals(Color(0xFF7DAEEC), darkColors.primary)
        assertEquals(Color(0xFF203550), darkColors.onPrimary)
        assertEquals(Color(0xFF1B4A83), darkColors.primaryContainer)
        assertEquals(Color(0xFFA9A9A9), darkColors.textSecondary)
        assertEquals(Color(0xFFF2B8B5), darkColors.error)
        assertEquals(Color(0xFF4ADE80), darkColors.profit)
        assertEquals(Color(0xFFF87171), darkColors.loss)
        assertEquals(Color.Black, darkColors.scrim)
    }

    @Test
    fun oledPaletteMatchesTheHouseStyle() {
        assertEquals(Color.Black, oledColors.background)
        assertEquals(Color(0xFF060606), oledColors.surface1)
        assertEquals(Color(0xFF7DAEEC), oledColors.primary)
        assertEquals(Color(0xFF203550), oledColors.onPrimary)
        assertEquals(Color(0xFF1B4A83), oledColors.primaryContainer)
        assertEquals(Color(0xFFA8A8A8), oledColors.textSecondary)
        assertEquals(Color(0xFFFFB4AB), oledColors.error)
        assertEquals(Color(0xFF4ADE80), oledColors.profit)
        assertEquals(Color(0xFFF87171), oledColors.loss)
        assertEquals(Color.Black, oledColors.scrim)
    }

    @Test
    fun accentsRegenerateTheAccentRoles() {
        val teal = letheColors(ThemeMode.Light, Accent.Teal)
        assertEquals(Color(0xFF127070), teal.primary)
        assertEquals(Color(0xFFE8F7F7), teal.primarySurface)
        assertEquals(Color(0xFFA9CCCB), teal.primaryLine)
        assertEquals(Color(0xFF406767), teal.secondary)
        assertEquals(Color(0xFF43628A), teal.tertiary)
        assertEquals(Color(0xFFC1EDED), teal.secondaryContainer)

        val orange = letheColors(ThemeMode.Dark, Accent.Orange)
        assertEquals(Color(0xFFE29572), orange.primary)
        assertEquals(Color(0xFF251A15), orange.primarySurface)
        assertEquals(Color(0xFF523528), orange.primaryLine)
        assertEquals(Color(0xFF7C5543), letheColors(ThemeMode.Light, Accent.Orange).secondary)
        assertEquals(Color(0xFFEABCA7), orange.secondary)
        assertEquals(Color(0xFFD3CE7A), orange.tertiary)
    }

    @Test
    fun accentPoolFollowsSelectedAccentAcrossThemes() {
        val alphas = mapOf(
            ThemeMode.Light to (0.32f to 0.15f),
            ThemeMode.Dark to (0.141f to 0.05f),
            ThemeMode.Oled to (0.09f to 0.032f),
        )
        for (theme in listOf(ThemeMode.Light, ThemeMode.Dark, ThemeMode.Oled)) {
            val (alphaA, alphaB) = alphas.getValue(theme)
            for (accent in Accent.entries) {
                val primary = letheColors(theme, accent).primary
                val glass = glassFor(theme, accent)
                assertPoolColor(primary, alphaA, glass.poolA)
                assertPoolColor(primary, alphaB, glass.poolB)
            }
        }
    }

    @Test
    fun defaultBluePoolMatchesClyTradeCalibration() {
        val light = glassFor(ThemeMode.Light, Accent.Blue)
        assertPoolColor(Color(0xFF35639C), 0.32f, light.poolA)
        assertPoolColor(Color(0xFF35639C), 0.15f, light.poolB)

        val dark = glassFor(ThemeMode.Dark, Accent.Blue)
        assertPoolColor(Color(0xFF7DAEEC), 0.141f, dark.poolA)
        assertPoolColor(Color(0xFF7DAEEC), 0.05f, dark.poolB)

        val oled = glassFor(ThemeMode.Oled, Accent.Blue)
        assertPoolColor(Color(0xFF7DAEEC), 0.09f, oled.poolA)
        assertPoolColor(Color(0xFF7DAEEC), 0.032f, oled.poolB)

        assertEquals(light, glassFor(ThemeMode.System, Accent.Blue))
        assertEquals(light, glassFor(ThemeMode.Light))
    }

    @Test
    fun glassLiftsMatchClyTradeCssShadows() {
        val light = glassFor(ThemeMode.Light, Accent.Blue)
        assertEquals(GlassLift(offsetY = 14.dp, blur = 36.dp, alpha = 0.07f), light.lift)
        assertEquals(GlassLift(offsetY = 2.dp, blur = 10.dp, alpha = 0.12f), light.subLift)
        assertEquals(
            listOf(
                GlassLift(offsetY = 8.dp, blur = 20.dp, spread = (-6).dp, alpha = 0.16f),
                GlassLift(offsetY = 2.dp, blur = 6.dp, alpha = 0.04f),
            ),
            light.chromeLift,
        )

        val dark = glassFor(ThemeMode.Dark, Accent.Blue)
        assertEquals(GlassLift(offsetY = 14.dp, blur = 36.dp, alpha = 0.22f), dark.lift)
        assertEquals(
            listOf(
                GlassLift(offsetY = 10.dp, blur = 24.dp, spread = (-8).dp, alpha = 0.50f),
                GlassLift(offsetY = 2.dp, blur = 8.dp, alpha = 0.24f),
            ),
            dark.chromeLift,
        )

        val oled = glassFor(ThemeMode.Oled, Accent.Blue)
        assertEquals(GlassLift(offsetY = 14.dp, blur = 36.dp, alpha = 0.22f), oled.lift)
        assertEquals(
            listOf(
                GlassLift(offsetY = 8.dp, blur = 20.dp, spread = (-6).dp, alpha = 0.35f),
                GlassLift(offsetY = 2.dp, blur = 6.dp, alpha = 0.18f),
            ),
            oled.chromeLift,
        )
    }

    @Test
    fun systemResolvesFromTheDeviceTheme() {
        assertEquals(ThemeMode.Light, ThemeMode.System.resolve(systemInDarkTheme = false))
        assertEquals(ThemeMode.Dark, ThemeMode.System.resolve(systemInDarkTheme = true))
    }

    @Test
    fun explicitModesIgnoreTheDeviceTheme() {
        assertEquals(ThemeMode.Light, ThemeMode.Light.resolve(systemInDarkTheme = true))
        assertEquals(ThemeMode.Dark, ThemeMode.Dark.resolve(systemInDarkTheme = false))
        assertEquals(ThemeMode.Oled, ThemeMode.Oled.resolve(systemInDarkTheme = false))
    }

    private fun assertPoolColor(expected: Color, alpha: Float, actual: Color) {
        assertEquals(expected.red, actual.red, 0.0005f)
        assertEquals(expected.green, actual.green, 0.0005f)
        assertEquals(expected.blue, actual.blue, 0.0005f)
        assertEquals(alpha, actual.alpha, 0.002f)
    }
}
