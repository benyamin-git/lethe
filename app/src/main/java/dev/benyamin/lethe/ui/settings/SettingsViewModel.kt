package dev.benyamin.lethe.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.BuildConfig
import dev.benyamin.lethe.data.db.dao.ConflictDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.library.ExclusionRepository
import dev.benyamin.lethe.data.library.LibraryScanner
import dev.benyamin.lethe.data.library.RescanResult
import dev.benyamin.lethe.data.logging.DebugLogStore
import dev.benyamin.lethe.data.settings.PlaybackSettings
import dev.benyamin.lethe.data.settings.SettingsRepository
import dev.benyamin.lethe.data.sync.MirrorManager
import dev.benyamin.lethe.data.sync.MirrorStatus
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import dev.benyamin.lethe.ui.theme.Accent
import dev.benyamin.lethe.ui.theme.FontMode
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
    val accent: Accent = Accent.Blue,
    val font: FontMode = FontMode.App,
    val glass: Boolean = true,
    val librarySize: Long = 0L,
    val version: String = BuildConfig.VERSION_NAME,
    val playback: PlaybackSettings = PlaybackSettings(),
    val rescanRunning: Boolean = false,
    val rescanResult: RescanResult? = null,
    val rescanFailed: Boolean = false,
    val sync: SettingsSyncState = SettingsSyncState(),
    val storage: MirrorStatus = MirrorStatus(),
    val exclusionCount: Int = 0,
)

data class SettingsSyncState(
    val connected: Boolean = false,
    val serverName: String? = null,
    val conflictCount: Int = 0,
)

data class SettingsActions(
    val setTheme: (ThemeMode) -> Unit,
    val setAccent: (Accent) -> Unit = {},
    val setFont: (FontMode) -> Unit,
    val setGlass: (Boolean) -> Unit,
    val setPauseOnHeadphoneDisconnect: (Boolean) -> Unit,
    val setKeepScreenOnInNowPlaying: (Boolean) -> Unit,
    val exportDebugLogs: () -> Unit,
    val rescanLibrary: () -> Unit,
    val openLibraryData: () -> Unit,
    val openStatsData: () -> Unit,
    val openSync: () -> Unit,
    val openConflicts: () -> Unit,
    val openStorage: () -> Unit = {},
    val openExclusions: () -> Unit = {},
    val openNetwork: () -> Unit = {},
    val openData: () -> Unit = {},
    val openAbout: () -> Unit = {},
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    trackDao: TrackDao,
    private val debugLogStore: DebugLogStore,
    private val libraryScanner: LibraryScanner,
    configRepository: ServerConfigRepository,
    conflictDao: ConflictDao,
    exclusions: ExclusionRepository,
    private val mirrorManager: MirrorManager,
) : ViewModel() {

    init {
        viewModelScope.launch { mirrorManager.refreshStatus() }
    }

    private data class ScanState(
        val running: Boolean = false,
        val result: RescanResult? = null,
        val failed: Boolean = false,
    )

    private data class ThemeSettings(
        val theme: ThemeMode,
        val accent: Accent,
        val font: FontMode,
        val glass: Boolean,
    )

    private data class CoreSettings(
        val theme: ThemeMode,
        val accent: Accent,
        val font: FontMode,
        val glass: Boolean,
        val librarySize: Long,
        val playback: PlaybackSettings,
        val scan: ScanState,
    )

    private val scanState = MutableStateFlow(ScanState())

    private val appearance = combine(
        settingsRepository.theme,
        settingsRepository.accent,
        settingsRepository.font,
        settingsRepository.glass,
    ) { theme, accent, font, glass -> ThemeSettings(theme, accent, font, glass) }

    val state: StateFlow<SettingsUiState> = combine(
        combine(
            appearance,
            trackDao.observeLibrarySize(),
            combine(settingsRepository.playback, scanState) { playback, scan ->
                playback to scan
            },
        ) { theme, librarySize, playbackAndScan ->
            CoreSettings(
                theme = theme.theme,
                accent = theme.accent,
                font = theme.font,
                glass = theme.glass,
                librarySize = librarySize,
                playback = playbackAndScan.first,
                scan = playbackAndScan.second,
            )
        },
        configRepository.config,
        conflictDao.observeCount(),
        combine(mirrorManager.status, exclusions.observeAll()) { storage, rows ->
            storage to rows.size
        },
    ) { core, config, conflicts, storageAndExclusions ->
        SettingsUiState(
            theme = core.theme,
            accent = core.accent,
            font = core.font,
            glass = core.glass,
            librarySize = core.librarySize,
            playback = core.playback,
            rescanRunning = core.scan.running,
            rescanResult = core.scan.result,
            rescanFailed = core.scan.failed,
            sync = SettingsSyncState(
                connected = config != null,
                serverName = config?.name,
                conflictCount = conflicts,
            ),
            storage = storageAndExclusions.first,
            exclusionCount = storageAndExclusions.second,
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

    fun setAccent(accent: Accent) {
        viewModelScope.launch { settingsRepository.setAccent(accent) }
    }

    fun setFont(mode: FontMode) {
        viewModelScope.launch { settingsRepository.setFont(mode) }
    }

    fun setGlass(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setGlass(enabled) }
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
