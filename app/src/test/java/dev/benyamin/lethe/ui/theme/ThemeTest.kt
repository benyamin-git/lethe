package dev.benyamin.lethe.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeTest {

    @Test
    fun lightPaletteMatchesTheMockup() {
        assertEquals(Color(0xFFFFFBFE), lightColors.background)
        assertEquals(Color(0xFFFFFFFF), lightColors.surface1)
        assertEquals(Color(0xFF35639C), lightColors.primary)
        assertEquals(Color(0xFFFFFFFF), lightColors.onPrimary)
        assertEquals(Color(0x611C1B1F), lightColors.scrim)
    }

    @Test
    fun darkPaletteMatchesTheMockup() {
        assertEquals(Color(0xFF141318), darkColors.background)
        assertEquals(Color(0xFF17161B), darkColors.surface1)
        assertEquals(Color(0xFF7DAEEC), darkColors.primary)
        assertEquals(Color(0xFF00284A), darkColors.onPrimary)
        assertEquals(Color(0x9E000000), darkColors.scrim)
    }

    @Test
    fun oledPaletteMatchesTheMockup() {
        assertEquals(Color.Black, oledColors.background)
        assertEquals(Color(0xFF060608), oledColors.surface1)
        assertEquals(Color(0xFF7DAEEC), oledColors.primary)
        assertEquals(Color(0xFF00284A), oledColors.onPrimary)
        assertEquals(Color(0xAD000000), oledColors.scrim)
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
