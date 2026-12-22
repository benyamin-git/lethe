package dev.benyamin.lethe.ui.sync

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.SyncStateEntity
import dev.benyamin.lethe.data.settings.TransferBlock
import dev.benyamin.lethe.data.sync.BlobRef
import dev.benyamin.lethe.data.sync.ConflictRepository
import dev.benyamin.lethe.data.sync.ConflictUi
import dev.benyamin.lethe.data.sync.MirrorManager
import dev.benyamin.lethe.data.sync.MirrorStatus
import dev.benyamin.lethe.data.sync.PendingSyncChanges
import dev.benyamin.lethe.data.sync.ServerConfig
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import dev.benyamin.lethe.data.sync.ServerStatus
import dev.benyamin.lethe.data.sync.ServerUrlSelector
import dev.benyamin.lethe.data.sync.SyncApiFactory
import dev.benyamin.lethe.data.sync.SyncError
import dev.benyamin.lethe.data.sync.SyncException
import dev.benyamin.lethe.data.sync.SyncProgress
import dev.benyamin.lethe.data.sync.SyncProgressStore
import dev.benyamin.lethe.data.sync.SyncStateRepository
import dev.benyamin.lethe.data.sync.SyncTrigger
import dev.benyamin.lethe.data.sync.TestResult
import dev.benyamin.lethe.data.sync.TokenStore
import dev.benyamin.lethe.data.sync.TransferActivity
import dev.benyamin.lethe.data.sync.UploadQueue
import dev.benyamin.lethe.data.sync.normalizeServerUrl
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SyncSetupUiState(
    val serverName: String = "",
    val urls: List<ServerUrlUi> = emptyList(),
    val tokenMasked: String = "",
    val deviceName: String = "",
    val status: SyncStatus? = null,
    val insecureHttp: Boolean = false,
    val testing: Boolean = false,
    val error: SyncSetupError? = null,
    val configured: Boolean = false,
    val authRevoked: Boolean = false,
    val busy: Boolean = false,
    val pendingInsecureHttp: Boolean = false,
    val progress: SyncProgress = SyncProgress(),
    val pendingChanges: Int = 0,
    val conflicts: List<ConflictUi> = emptyList(),
    val missing: List<BlobRef> = emptyList(),
    val mirrorStatus: MirrorStatus = MirrorStatus(),
    val downloads: TransferActivity = TransferActivity(),
    val uploads: TransferActivity = TransferActivity(),
    /** Tracks with a usable file on this device. */
    val localTracks: Int = 0,
    /** Tracks in this device's library, including ones not downloaded yet. */
    val libraryTracks: Int = 0,
)

data class SyncStatus(
    val online: Boolean,
    val lastSyncAt: Long?,
    val deviceCount: Int,
    val storageUsedBytes: Long,
    val quotaBytes: Long?,
    val conflictCount: Int,
    val serverTracks: Int = 0,
    val serverPlaylists: Int = 0,
)

data class ServerUrlUi(val url: String, val lastWorking: Boolean)

sealed interface SyncSetupError {
    data object NoServerUrl : SyncSetupError
    data object InvalidUrl : SyncSetupError
    data object TokenRequired : SyncSetupError
    data object TokenRejected : SyncSetupError
    data object Offline : SyncSetupError
    data class Http(val code: Int) : SyncSetupError
    data object InvalidResponse : SyncSetupError
    data class Conflicts(val count: Int) : SyncSetupError
    data class TransfersBlocked(val block: TransferBlock) : SyncSetupError
    data object SaveFailed : SyncSetupError
    data object SyncFailed : SyncSetupError
}

data class SyncSetupActions(
    val back: () -> Unit = {},
    val setServerName: (String) -> Unit = {},
    val setDeviceName: (String) -> Unit = {},
    val setToken: (String) -> Unit = {},
    val addUrl: (String) -> Unit = {},
    val removeUrl: (String) -> Unit = {},
    val moveUrlUp: (String) -> Unit = {},
    val moveUrlDown: (String) -> Unit = {},
    val testConnection: () -> Unit = {},
    val save: () -> Unit = {},
    val confirmInsecureHttp: () -> Unit = {},
    val dismissInsecureHttp: () -> Unit = {},
    val syncNow: () -> Unit = {},
    val downloadAll: () -> Unit = {},
    val openNetwork: () -> Unit = {},
    val openConflicts: () -> Unit = {},
    val openConflict: (String) -> Unit = {},
)

/**
 * Owns the editable server form and the read-only sync status. Saving is
 * explicit: edits never leave the device until the user presses the save
 * action, and plain HTTP needs a one-time acknowledgement first.
 */
@HiltViewModel
class SyncViewModel @Inject constructor(
    private val configRepository: ServerConfigRepository,
    private val tokenStore: TokenStore,
    private val selector: ServerUrlSelector,
    private val apiFactory: SyncApiFactory,
    private val syncState: SyncStateRepository,
    private val conflictRepository: ConflictRepository,
    private val progressStore: SyncProgressStore,
    pendingChanges: PendingSyncChanges,
    private val syncTrigger: SyncTrigger,
    private val trackDao: TrackDao,
    private val mirrorManager: MirrorManager,
    private val uploadQueue: UploadQueue,
) : ViewModel() {

    private val _state = MutableStateFlow(
        SyncSetupUiState(
            serverName = DEFAULT_SERVER_NAME,
            deviceName = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android",
        ),
    )
    val state: StateFlow<SyncSetupUiState> = _state.asStateFlow()

    private var appliedConfig: ServerConfig? = null
    private var pendingToken: String? = null
    private var remoteStatus: ServerStatus? = null
    private var remoteReachable = false
    private var httpAcknowledged = false
    private var lastWorking: String? = null
    private var conflictCount = 0
    private var lastSyncAt: Long? = null

    private data class Snapshot(
        val config: ServerConfig?,
        val revoked: Boolean,
        val sync: SyncStateEntity?,
        val conflicts: List<ConflictUi>,
        val acknowledged: Boolean,
        val progress: SyncProgress,
        val pendingChanges: Int,
        val live: LiveState,
    )

    private data class LiveState(
        val mirror: MirrorStatus = MirrorStatus(),
        val missing: List<BlobRef> = emptyList(),
        val downloads: TransferActivity = TransferActivity(),
        val uploads: TransferActivity = TransferActivity(),
        val localTracks: Int = 0,
        val libraryTracks: Int = 0,
    )

    init {
        viewModelScope.launch { mirrorManager.refreshStatus() }
        viewModelScope.launch {
            val trackCounts = combine(
                trackDao.observeCount(),
                trackDao.observeLocalCount(),
            ) { library, local -> library to local }
            val live = combine(
                mirrorManager.status,
                mirrorManager.missing,
                mirrorManager.downloads,
                uploadQueue.transfers,
                trackCounts,
            ) { mirror, missing, downloads, uploads, counts ->
                LiveState(
                    mirror = mirror,
                    missing = missing,
                    downloads = downloads,
                    uploads = uploads,
                    localTracks = counts.second,
                    libraryTracks = counts.first,
                )
            }
            combine(
                combine(
                    configRepository.config,
                    configRepository.authRevoked,
                    syncState.observe(),
                    conflictRepository.observeAll(),
                    configRepository.insecureHttpAcknowledged,
                ) { config, revoked, sync, conflicts, acknowledged ->
                    Snapshot(
                        config = config,
                        revoked = revoked,
                        sync = sync,
                        conflicts = conflicts,
                        acknowledged = acknowledged,
                        progress = SyncProgress(),
                        pendingChanges = 0,
                        live = LiveState(),
                    )
                },
                progressStore.progress,
                pendingChanges.observe(),
                live,
            ) { snapshot, progress, pending, currentLive ->
                snapshot.copy(
                    progress = progress,
                    pendingChanges = pending,
                    live = currentLive,
                )
            }.collect { snapshot -> apply(snapshot) }
        }
        viewModelScope.launch {
            selector.lastWorking.collect { url ->
                lastWorking = url
                _state.update { current ->
                    current.copy(urls = markActive(current.urls, url))
                }
            }
        }
        viewModelScope.launch {
            if (tokenStore.get() != null) {
                _state.update { it.copy(tokenMasked = MASKED_TOKEN) }
            }
        }
    }

    fun setServerName(name: String) {
        _state.update { it.copy(serverName = name, error = null) }
    }

    fun setDeviceName(name: String) {
        _state.update { it.copy(deviceName = name, error = null) }
    }

    fun setToken(token: String) {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) {
            _state.update { it.copy(error = SyncSetupError.TokenRequired) }
            return
        }
        pendingToken = trimmed
        _state.update { it.copy(tokenMasked = MASKED_TOKEN, error = null) }
    }

    fun addUrl(raw: String) {
        val normalized = normalizeServerUrl(raw)
        if (normalized == null) {
            _state.update { it.copy(error = SyncSetupError.InvalidUrl) }
            return
        }
        if (_state.value.urls.any { url -> url.url == normalized }) {
            return
        }
        setUrls(_state.value.urls + ServerUrlUi(normalized, normalized == lastWorking))
        _state.update { it.copy(error = null) }
    }

    fun removeUrl(url: String) {
        setUrls(_state.value.urls.filterNot { entry -> entry.url == url })
    }

    fun moveUrlUp(url: String) = moveUrl(url, -1)

    fun moveUrlDown(url: String) = moveUrl(url, 1)

    private fun moveUrl(url: String, delta: Int) {
        val urls = _state.value.urls.toMutableList()
        val index = urls.indexOfFirst { entry -> entry.url == url }
        val target = index + delta
        if (index < 0 || target !in urls.indices) {
            return
        }
        urls.add(target, urls.removeAt(index))
        setUrls(urls)
    }

    fun testConnection() {
        if (_state.value.testing) {
            return
        }
        viewModelScope.launch {
            val urls = normalizedUrls() ?: return@launch
            if (urls.isEmpty()) {
                setError(SyncSetupError.NoServerUrl)
                return@launch
            }
            val pending = pendingToken
            val token = pending ?: tokenStore.get()
            if (token.isNullOrBlank()) {
                setError(SyncSetupError.TokenRequired)
                return@launch
            }
            _state.update { it.copy(testing = true, error = null) }
            when (val result = configRepository.test(urls.first(), token)) {
                is TestResult.Success -> {
                    remoteStatus = result.status
                    remoteReachable = true
                    selector.markSuccess(urls.first())
                    _state.update {
                        it.copy(testing = false, status = currentStatus(online = true))
                    }
                }
                is TestResult.Failure -> {
                    remoteReachable = false
                    if (result.error == SyncError.TokenRevoked && pending == null) {
                        configRepository.markAuthRevoked()
                    }
                    _state.update {
                        it.copy(
                            testing = false,
                            status = currentStatus(online = false),
                            error = result.error.toSetupError(),
                        )
                    }
                }
            }
        }
    }

    fun save() {
        val urls = normalizedUrls() ?: return
        if (urls.isEmpty()) {
            setError(SyncSetupError.NoServerUrl)
            return
        }
        if (!httpAcknowledged && containsInsecureHttp(urls)) {
            _state.update { it.copy(pendingInsecureHttp = true) }
            return
        }
        persist(urls)
    }

    fun confirmInsecureHttp() {
        viewModelScope.launch {
            configRepository.acknowledgeInsecureHttp()
            httpAcknowledged = true
            _state.update { it.copy(pendingInsecureHttp = false) }
            normalizedUrls()?.let { urls -> persist(urls) }
        }
    }

    fun dismissInsecureHttp() {
        _state.update { it.copy(pendingInsecureHttp = false) }
    }

    private fun persist(urls: List<String>) {
        viewModelScope.launch {
            val token = pendingToken ?: tokenStore.get()
            if (token.isNullOrBlank()) {
                setError(SyncSetupError.TokenRequired)
                return@launch
            }

            val existing = configRepository.config.first()
            val current = _state.value
            val config = ServerConfig(
                id = existing?.id ?: UUID.randomUUID().toString(),
                name = current.serverName.trim().ifBlank {
                    existing?.name ?: DEFAULT_SERVER_NAME
                },
                urls = urls,
                deviceName = current.deviceName.trim().ifBlank { DEFAULT_DEVICE_NAME },
            )
            try {
                configRepository.save(config, token)
                pendingToken = null
                _state.update {
                    it.copy(
                        configured = true,
                        serverName = config.name,
                        deviceName = config.deviceName,
                        tokenMasked = MASKED_TOKEN,
                        insecureHttp = containsInsecureHttp(urls),
                        error = null,
                        pendingInsecureHttp = false,
                    )
                }
                refreshStatus()
            } catch (error: Exception) {
                setError(SyncSetupError.SaveFailed)
            }
        }
    }

    fun syncNow() {
        if (_state.value.busy || !_state.value.configured) {
            return
        }
        _state.update { it.copy(error = null) }
        syncTrigger.request(foreground = true)
    }

    /**
     * Pulls any server tracks this device does not know yet and asks the
     * mirror to fetch every missing audio file and cover.
     */
    fun downloadAll() {
        val current = _state.value
        if (!current.configured || current.authRevoked || current.busy ||
            current.downloads.running
        ) {
            return
        }
        _state.update { it.copy(error = null) }
        syncTrigger.request(foreground = true)
    }

    private suspend fun apply(snapshot: Snapshot) {
        httpAcknowledged = snapshot.acknowledged
        conflictCount = snapshot.conflicts.size
        val incomingSyncAt = listOfNotNull(
            snapshot.sync?.lastPullAt,
            snapshot.sync?.lastPushAt,
        ).maxOrNull()
        val syncCompleted = incomingSyncAt != lastSyncAt
        lastSyncAt = incomingSyncAt

        val config = snapshot.config
        val configChanged = config != appliedConfig
        if (configChanged) {
            appliedConfig = config
            if (config != null) {
                val hasToken = tokenStore.get() != null
                _state.update {
                    it.copy(
                        serverName = config.name,
                        urls = config.urls.map { url ->
                            ServerUrlUi(url, url == lastWorking)
                        },
                        deviceName = config.deviceName,
                        tokenMasked = if (hasToken) MASKED_TOKEN else "",
                        insecureHttp = containsInsecureHttp(config.urls),
                        configured = true,
                    )
                }
                refreshStatus()
                refreshMirrorStatus()
            }
        }

        val progress = snapshot.progress
        _state.update {
            it.copy(
                configured = config != null,
                authRevoked = snapshot.revoked,
                status = currentStatus(online = remoteReachable && !snapshot.revoked),
                insecureHttp = containsInsecureHttp(it.urls.map { url -> url.url }),
                progress = progress,
                pendingChanges = snapshot.pendingChanges,
                busy = progress.running,
                conflicts = snapshot.conflicts,
                missing = snapshot.live.missing,
                mirrorStatus = snapshot.live.mirror,
                downloads = snapshot.live.downloads,
                uploads = snapshot.live.uploads,
                localTracks = snapshot.live.localTracks,
                libraryTracks = snapshot.live.libraryTracks,
            )
        }
        if (syncCompleted && !configChanged && config != null) {
            refreshStatus()
            refreshMirrorStatus()
        }
    }

    private fun refreshMirrorStatus() {
        viewModelScope.launch { mirrorManager.refreshStatus() }
    }

    private fun refreshStatus() {
        viewModelScope.launch {
            val config = configRepository.config.first() ?: return@launch
            if (configRepository.authRevoked.first()) {
                remoteReachable = false
                _state.update {
                    it.copy(
                        authRevoked = true,
                        status = currentStatus(online = false),
                    )
                }
                return@launch
            }
            val url = selector.current() ?: return@launch
            try {
                val status = apiFactory.create(url).status()
                remoteStatus = status
                remoteReachable = true
                selector.markSuccess(url)
                _state.update { it.copy(status = currentStatus(online = true)) }
            } catch (error: SyncException) {
                remoteReachable = false
                if (error.error == SyncError.TokenRevoked) {
                    configRepository.markAuthRevoked()
                }
                _state.update {
                    it.copy(
                        authRevoked = it.authRevoked || error.error == SyncError.TokenRevoked,
                        status = currentStatus(online = false),
                    )
                }
            }
        }
    }

    private fun normalizedUrls(): List<String>? {
        val normalized = _state.value.urls.map { entry ->
            normalizeServerUrl(entry.url) ?: run {
                setError(SyncSetupError.InvalidUrl)
                return null
            }
        }
        return normalized.distinct()
    }

    private fun setUrls(urls: List<ServerUrlUi>) {
        _state.update {
            it.copy(
                urls = urls,
                insecureHttp = containsInsecureHttp(urls.map { entry -> entry.url }),
            )
        }
    }

    private fun setError(error: SyncSetupError) {
        _state.update { it.copy(error = error) }
    }

    private fun currentStatus(online: Boolean): SyncStatus = SyncStatus(
        online = online,
        lastSyncAt = lastSyncAt,
        deviceCount = remoteStatus?.devices ?: 0,
        storageUsedBytes = remoteStatus?.storageUsedBytes ?: 0L,
        quotaBytes = remoteStatus?.quotaBytes,
        conflictCount = conflictCount,
        serverTracks = remoteStatus?.tracks ?: 0,
        serverPlaylists = remoteStatus?.playlists ?: 0,
    )

    private fun markActive(urls: List<ServerUrlUi>, active: String?): List<ServerUrlUi> =
        urls.map { entry -> entry.copy(lastWorking = entry.url == active) }

    private fun SyncError.toSetupError(): SyncSetupError = when (this) {
        SyncError.Offline, is SyncError.Network -> SyncSetupError.Offline
        SyncError.TokenRevoked -> SyncSetupError.TokenRejected
        is SyncError.Http -> SyncSetupError.Http(code)
        is SyncError.InvalidResponse -> SyncSetupError.InvalidResponse
    }

    private companion object {
        const val MASKED_TOKEN = "••••••••"
        const val DEFAULT_SERVER_NAME = "Lethe"
        const val DEFAULT_DEVICE_NAME = "Android"
    }
}

/** True when any configured URL would send traffic without TLS. */
internal fun containsInsecureHttp(urls: List<String>): Boolean =
    urls.any { url -> url.startsWith("http://", ignoreCase = true) }

/** The blocking confirmation is only needed before the first HTTP save. */
internal fun requiresInsecureHttpConfirmation(
    urls: List<String>,
    acknowledged: Boolean,
): Boolean = !acknowledged && containsInsecureHttp(urls)

/** Android 17 gates local-network sockets behind a runtime permission. */
internal fun requiresLocalNetworkPermission(
    sdkInt: Int,
    granted: Boolean,
    defined: Boolean,
): Boolean = sdkInt >= 37 && defined && !granted
