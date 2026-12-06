package dev.benyamin.lethe.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.BuildConfig
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.logging.DebugLogStore
import dev.benyamin.lethe.data.settings.PlaybackSettings
import dev.benyamin.lethe.data.settings.SettingsRepository
import dev.benyamin.lethe.ui.theme.ThemeMode
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SettingsUiState(
    val theme: ThemeMode = ThemeMode.System,
    val librarySize: Long = 0L,
    val version: String = BuildConfig.VERSION_NAME,
    val playback: PlaybackSettings = PlaybackSettings(),
)

data class SettingsActions(
    val setTheme: (ThemeMode) -> Unit,
    val setPauseOnHeadphoneDisconnect: (Boolean) -> Unit,
    val setKeepScreenOnInNowPlaying: (Boolean) -> Unit,
    val exportDebugLogs: () -> Unit,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    trackDao: TrackDao,
    private val debugLogStore: DebugLogStore,
) : ViewModel() {

    val state: StateFlow<SettingsUiState> = combine(
        settingsRepository.theme,
        trackDao.observeLibrarySize(),
        settingsRepository.playback,
    ) { theme, librarySize, playback ->
        SettingsUiState(
            theme = theme,
            librarySize = librarySize,
            playback = playback,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    val onboardingCompleted: StateFlow<Boolean?> = settingsRepository.onboardingCompleted
        .map<Boolean, Boolean?> { completed -> completed }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    private val _exportedLogs = MutableStateFlow<File?>(null)
    val exportedLogs: StateFlow<File?> = _exportedLogs.asStateFlow()

    fun setTheme(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setTheme(mode) }
    }

    fun setPauseOnHeadphoneDisconnect(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setPauseOnHeadphoneDisconnect(enabled) }
    }

    fun setKeepScreenOnInNowPlaying(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setKeepScreenOnInNowPlaying(enabled) }
    }

    fun exportDebugLogs() {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { debugLogStore.export() }
            _exportedLogs.value = file
        }
    }

    fun onLogsShareHandled() {
        _exportedLogs.value = null
    }
}
