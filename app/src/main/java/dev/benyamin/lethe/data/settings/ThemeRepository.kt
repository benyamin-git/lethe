package dev.benyamin.lethe.data.settings

import dev.benyamin.lethe.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow

interface ThemeRepository {

    val theme: Flow<ThemeMode>

    suspend fun setTheme(mode: ThemeMode)
}
