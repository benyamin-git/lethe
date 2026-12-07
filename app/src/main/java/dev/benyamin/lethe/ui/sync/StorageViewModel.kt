package dev.benyamin.lethe.ui.sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.library.ExclusionRepository
import dev.benyamin.lethe.data.library.ExclusionUi
import dev.benyamin.lethe.data.sync.MirrorManager
import dev.benyamin.lethe.data.sync.MirrorStatus
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import dev.benyamin.lethe.data.sync.ServerStatus
import dev.benyamin.lethe.data.sync.ServerUrlSelector
import dev.benyamin.lethe.data.sync.SyncApiFactory
import dev.benyamin.lethe.data.sync.SyncError
import dev.benyamin.lethe.data.sync.SyncException
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ServerStorageUi(
    val usedBytes: Long,
    val quotaBytes: Long?,
    val deviceCount: Int,
    val trackCount: Int,
)

data class StorageUiState(
    val localBytes: Long = 0,
    val freeBytes: Long = 0,
    val missingBlobs: Int = 0,
    val missingBytes: Long = 0,
    val lowStorage: Boolean = false,
    val shortfallBytes: Long = 0,
    val exclusions: List<ExclusionUi> = emptyList(),
    val server: ServerStorageUi? = null,
    val serverConfigured: Boolean = false,
    val serverLoading: Boolean = false,
    val serverFailed: Boolean = false,
)

data class StorageActions(
    val restoreTrack: (String) -> Unit,
    val restoreAll: () -> Unit,
    val openExclusions: () -> Unit = {},
)

/**
 * Device storage, server storage and exclusions in one screen. Local bytes are
 * counted from rows that still have a file, so excluding a track frees the
 * number immediately; the server numbers come from `/api/v1/status`.
 */
@HiltViewModel
class StorageViewModel @Inject constructor(
    trackDao: TrackDao,
    private val exclusions: ExclusionRepository,
    private val mirror: MirrorManager,
    private val configRepository: ServerConfigRepository,
    private val selector: ServerUrlSelector,
    private val apiFactory: SyncApiFactory,
) : ViewModel() {

    private data class ServerState(
        val status: ServerStorageUi?,
        val configured: Boolean,
        val loading: Boolean,
        val failed: Boolean,
    )

    private val server = MutableStateFlow(ServerState(null, false, false, false))

    init {
        viewModelScope.launch { mirror.refreshStatus() }
        viewModelScope.launch {
            configRepository.config.collectLatest { config ->
                if (config == null || configRepository.authRevoked.first()) {
                    server.value = ServerState(null, config != null, false, false)
                    return@collectLatest
                }
                loadServer()
            }
        }
    }

    val state: StateFlow<StorageUiState> = combine(
        combine(
            trackDao.observeLibrarySize(),
            exclusions.observeAll(),
            mirror.status,
        ) { localBytes, excluded, mirrorStatus ->
            Triple(localBytes, excluded, mirrorStatus)
        },
        server,
    ) { (localBytes, excluded, mirrorStatus), serverState ->
        StorageUiState(
            localBytes = localBytes,
            freeBytes = mirrorStatus.freeBytes,
            missingBlobs = mirrorStatus.missingBlobs,
            missingBytes = mirrorStatus.bytesNeeded,
            lowStorage = mirrorStatus.lowStorage,
            shortfallBytes = mirrorStatus.shortfallBytes,
            exclusions = excluded,
            server = serverState.status,
            serverConfigured = serverState.configured,
            serverLoading = serverState.loading,
            serverFailed = serverState.failed,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StorageUiState(),
    )

    fun restoreTrack(trackId: String) {
        viewModelScope.launch {
            exclusions.restoreTrack(trackId)
            mirror.refreshStatus()
        }
    }

    fun restoreAll() {
        viewModelScope.launch {
            exclusions.restoreAll()
            mirror.refreshStatus()
        }
    }

    private suspend fun loadServer() {
        val current = server.value
        server.value = current.copy(configured = true, loading = true, failed = false)
        try {
            val url = selector.current()
            if (url == null) {
                server.value = ServerState(null, true, false, true)
                return
            }
            val status: ServerStatus = apiFactory.create(url).status()
            selector.markSuccess(url)
            server.value = ServerState(
                status = ServerStorageUi(
                    usedBytes = status.storageUsedBytes,
                    quotaBytes = status.quotaBytes,
                    deviceCount = status.devices,
                    trackCount = status.tracks,
                ),
                configured = true,
                loading = false,
                failed = false,
            )
        } catch (error: SyncException) {
            if (error.error == SyncError.TokenRevoked) {
                configRepository.markAuthRevoked()
            }
            server.value = ServerState(null, true, false, true)
        }
    }
}
