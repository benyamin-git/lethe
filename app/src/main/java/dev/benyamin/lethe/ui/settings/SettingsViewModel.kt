package dev.benyamin.lethe.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.BuildConfig
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.library.LibraryScanner
import dev.benyamin.lethe.data.library.RescanResult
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
    val rescanRunning: Boolean = false,
    val rescanResult: RescanResult? = null,
    val rescanFailed: Boolean = false,
)

data class SettingsActions(
    val setTheme: (ThemeMode) -> Unit,
    val setPauseOnHeadphoneDisconnect: (Boolean) -> Unit,
    val setKeepScreenOnInNowPlaying: (Boolean) -> Unit,
    val exportDebugLogs: () -> Unit,
    val rescanLibrary: () -> Unit,
    val openLibraryData: () -> Unit,
    val openStatsData: () -> Unit,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    trackDao: TrackDao,
    private val debugLogStore: DebugLogStore,
    private val libraryScanner: LibraryScanner,
) : ViewModel() {

    private data class ScanState(
        val running: Boolean = false,
        val result: RescanResult? = null,
        val failed: Boolean = false,
    )

    private val scanState = MutableStateFlow(ScanState())

    val state: StateFlow<SettingsUiState> = combine(
        settingsRepository.theme,
        trackDao.observeLibrarySize(),
        settingsRepository.playback,
        scanState,
    ) { theme, librarySize, playback, scan ->
        SettingsUiState(
            theme = theme,
            librarySize = librarySize,
            playback = playback,
            rescanRunning = scan.running,
            rescanResult = scan.result,
            rescanFailed = scan.failed,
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

    fun rescanLibrary() {
        if (scanState.value.running) return
        viewModelScope.launch {
            scanState.value = ScanState(running = true)
            runCatching { libraryScanner.rescan() }
                .onSuccess { result -> scanState.value = ScanState(result = result) }
                .onFailure { scanState.value = ScanState(failed = true) }
        }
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
