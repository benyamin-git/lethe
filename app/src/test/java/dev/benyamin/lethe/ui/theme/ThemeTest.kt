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
}
