package dev.benyamin.lethe.data.settings

import dev.benyamin.lethe.ui.theme.Accent
import dev.benyamin.lethe.ui.theme.FontMode
import dev.benyamin.lethe.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow

interface ThemeRepository {

    val theme: Flow<ThemeMode>

    val accent: Flow<Accent>

    val font: Flow<FontMode>

    val glass: Flow<Boolean>

    suspend fun setTheme(mode: ThemeMode)

    suspend fun setAccent(accent: Accent)

    suspend fun setFont(mode: FontMode)

    suspend fun setGlass(enabled: Boolean)
}
