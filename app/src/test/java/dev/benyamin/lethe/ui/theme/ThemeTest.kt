package dev.benyamin.lethe.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeTest {

    @Test
    fun lightPaletteMatchesTheMockup() {
        assertEquals(Color(0xFFFCFCFC), lightColors.background)
        assertEquals(Color(0xFFFFFFFF), lightColors.surface1)
        assertEquals(Color(0xFF35639C), lightColors.primary)
        assertEquals(Color(0xFFFFFFFF), lightColors.onPrimary)
        assertEquals(Color(0x611C1C1C), lightColors.scrim)
    }

    @Test
    fun darkPaletteMatchesTheMockup() {
        assertEquals(Color(0xFF141414), darkColors.background)
        assertEquals(Color(0xFF171717), darkColors.surface1)
        assertEquals(Color(0xFF7DAEEC), darkColors.primary)
        assertEquals(Color(0xFF203550), darkColors.onPrimary)
        assertEquals(Color(0x9E000000), darkColors.scrim)
    }

    @Test
    fun oledPaletteMatchesTheMockup() {
        assertEquals(Color.Black, oledColors.background)
        assertEquals(Color(0xFF060606), oledColors.surface1)
        assertEquals(Color(0xFF7DAEEC), oledColors.primary)
        assertEquals(Color(0xFF203550), oledColors.onPrimary)
        assertEquals(Color(0xAD000000), oledColors.scrim)
    }

    @Test
    fun accentsRegenerateTheAccentRoles() {
        val teal = letheColors(ThemeMode.Light, Accent.Teal)
        assertEquals(Color(0xFF127070), teal.primary)
        assertEquals(Color(0xFFE8F7F7), teal.primarySurface)
        assertEquals(Color(0xFFA9CCCB), teal.primaryLine)
        assertEquals(Color(0xFF0C6D6D), teal.secondary)

        val orange = letheColors(ThemeMode.Dark, Accent.Orange)
        assertEquals(Color(0xFFE29572), orange.primary)
        assertEquals(Color(0xFF251A15), orange.primarySurface)
        assertEquals(Color(0xFF523528), orange.primaryLine)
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
