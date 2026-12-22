package dev.benyamin.lethe.ui.sync

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.db.dao.ExclusionDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.SyncStateEntity
import dev.benyamin.lethe.data.library.ExclusionRepository
import dev.benyamin.lethe.data.settings.TransferBlock
import dev.benyamin.lethe.data.sync.BlobRef
import dev.benyamin.lethe.data.sync.ConflictRepository
import dev.benyamin.lethe.data.sync.ConflictUi
import dev.benyamin.lethe.data.sync.MirrorManager
import dev.benyamin.lethe.data.sync.MirrorStatus
import dev.benyamin.lethe.data.sync.MirrorTrigger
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
    val localBytes: Long = 0L,
    val excludedCount: Int = 0,
    val pendingUploads: Int = 0,
    val pendingUploadBytes: Long = 0L,
    val lastCheckedAt: Long? = null,
    val refreshing: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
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
    val downloadRef: (BlobRef) -> Unit = {},
    val cancelSync: () -> Unit = {},
    val pauseDownloads: () -> Unit = {},
    val refresh: () -> Unit = {},
    val discardChanges: () -> Unit = {},
    val excludeTrack: (String) -> Unit = {},
    val restoreExclusions: () -> Unit = {},
    val openStorage: () -> Unit = {},
    val openExclusions: () -> Unit = {},
    val openAlbum: (String) -> Unit = {},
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
    private val mirrorTrigger: MirrorTrigger,
    private val trackDao: TrackDao,
    private val exclusionDao: ExclusionDao,
    private val exclusionRepository: ExclusionRepository,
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
        val localBytes: Long = 0L,
        val excludedCount: Int = 0,
        val pendingUploads: Int = 0,
        val pendingUploadBytes: Long = 0L,
    )

    private data class LibraryCounts(
        val library: Int,
        val local: Int,
        val localBytes: Long,
        val excluded: Int,
        val pendingUploads: Int,
        val pendingUploadBytes: Long,
    )

    init {
        viewModelScope.launch { mirrorManager.refreshStatus() }
        viewModelScope.launch {
            val trackCounts = combine(
                trackDao.observeCount(),
                trackDao.observeLocalCount(),
                trackDao.observeLibrarySize(),
                exclusionDao.observeAll(),
            ) { library, local, localBytes, exclusions ->
                LibraryCounts(
                    library = library,
                    local = local,
                    localBytes = localBytes,
                    excluded = exclusions.size,
                    pendingUploads = 0,
                    pendingUploadBytes = 0L,
                )
            }
            val counts = combine(trackCounts, uploadQueue.observe()) { current, pending ->
                current.copy(
                    pendingUploads = pending.size,
                    pendingUploadBytes = pending.sumOf { request -> request.size },
                )
            }
            val live = combine(
                mirrorManager.status,
                mirrorManager.missing,
                mirrorManager.downloads,
                uploadQueue.transfers,
                counts,
            ) { mirror, missing, downloads, uploads, libraryCounts ->
                LiveState(
                    mirror = mirror,
                    missing = missing,
                    downloads = downloads,
                    uploads = uploads,
                    localTracks = libraryCounts.local,
                    libraryTracks = libraryCounts.library,
                    localBytes = libraryCounts.localBytes,
                    excludedCount = libraryCounts.excluded,
                    pendingUploads = libraryCounts.pendingUploads,
                    pendingUploadBytes = libraryCounts.pendingUploadBytes,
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
        markDirty()
    }

    fun setDeviceName(name: String) {
        _state.update { it.copy(deviceName = name, error = null) }
        markDirty()
    }

    fun setToken(token: String) {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) {
            _state.update { it.copy(error = SyncSetupError.TokenRequired) }
            return
        }
        pendingToken = trimmed
        _state.update { it.copy(tokenMasked = MASKED_TOKEN, error = null) }
        markDirty()
    }

    fun discardChanges() {
        val config = appliedConfig ?: return
        pendingToken = null
        viewModelScope.launch {
            val hasToken = tokenStore.get() != null
            _state.update {
                it.copy(
                    serverName = config.name,
                    deviceName = config.deviceName,
                    urls = config.urls.map { url -> ServerUrlUi(url, url == lastWorking) },
                    tokenMasked = if (hasToken) MASKED_TOKEN else "",
                    insecureHttp = containsInsecureHttp(config.urls),
                    hasUnsavedChanges = false,
                    error = null,
                    pendingInsecureHttp = false,
                )
            }
        }
    }

    fun refresh() {
        _state.update { it.copy(refreshing = true) }
        refreshStatus()
        refreshMirrorStatus()
    }

    fun cancelSync() {
        syncTrigger.cancel()
    }

    fun pauseDownloads() {
        mirrorTrigger.cancel()
    }

    fun excludeTrack(trackId: String) {
        viewModelScope.launch {
            exclusionRepository.excludeTrack(trackId)
            mirrorManager.refreshStatus()
        }
    }

    fun restoreExclusions() {
        viewModelScope.launch {
            exclusionRepository.restoreAll()
            mirrorManager.refreshStatus()
        }
    }

    fun downloadRef(ref: BlobRef) {
        val current = _state.value
        if (!current.configured || current.authRevoked || current.downloads.running) {
            return
        }
        _state.update { it.copy(error = null) }
        viewModelScope.launch { mirrorManager.downloadSingle(ref) }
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
                        it.copy(
                            testing = false,
                            status = currentStatus(online = true),
                            lastCheckedAt = System.currentTimeMillis(),
                        )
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
                            lastCheckedAt = System.currentTimeMillis(),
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
                        hasUnsavedChanges = false,
                    )
                }
                refreshStatus()
            } catch (error: Exception) {
                setError(SyncSetupError.SaveFailed)
            }
        }
    }

    fun syncNow() {
        val current = _state.value
        if (current.busy || !current.configured || current.authRevoked) {
            return
        }
        _state.update { it.copy(error = null) }
        syncTrigger.request(foreground = true)
    }

    /** Starts a mirror pass for files already known to be missing. */
    fun downloadAll() {
        val current = _state.value
        if (!current.configured || current.authRevoked || current.downloads.running ||
            current.mirrorStatus.lowStorage
        ) {
            return
        }
        _state.update { it.copy(error = null) }
        mirrorTrigger.request()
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
                        hasUnsavedChanges = false,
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
                localBytes = snapshot.live.localBytes,
                excludedCount = snapshot.live.excludedCount,
                pendingUploads = snapshot.live.pendingUploads,
                pendingUploadBytes = snapshot.live.pendingUploadBytes,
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
            try {
                val config = configRepository.config.first()
                if (config == null) return@launch
                if (configRepository.authRevoked.first()) {
                    remoteReachable = false
                    _state.update {
                        it.copy(
                            authRevoked = true,
                            status = currentStatus(online = false),
                            lastCheckedAt = System.currentTimeMillis(),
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
                    _state.update {
                        it.copy(
                            status = currentStatus(online = true),
                            lastCheckedAt = System.currentTimeMillis(),
                        )
                    }
                } catch (error: SyncException) {
                    remoteReachable = false
                    if (error.error == SyncError.TokenRevoked) {
                        configRepository.markAuthRevoked()
                    }
                    _state.update {
                        it.copy(
                            authRevoked = it.authRevoked || error.error == SyncError.TokenRevoked,
                            status = currentStatus(online = false),
                            lastCheckedAt = System.currentTimeMillis(),
                        )
                    }
                }
            } finally {
                _state.update { it.copy(refreshing = false) }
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
        markDirty()
    }

    private fun markDirty() {
        _state.update { it.copy(hasUnsavedChanges = dirtyState(it)) }
    }

    private fun dirtyState(current: SyncSetupUiState): Boolean {
        if (pendingToken != null) return true
        val config = appliedConfig ?: return false
        return current.serverName != config.name ||
            current.deviceName != config.deviceName ||
            current.urls.map { entry -> entry.url } != config.urls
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

    private companion object {
        const val MASKED_TOKEN = "••••••••"
        const val DEFAULT_SERVER_NAME = "Lethe"
        const val DEFAULT_DEVICE_NAME = "Android"
    }
}

internal fun SyncError.toSetupError(): SyncSetupError = when (this) {
    SyncError.Offline, is SyncError.Network -> SyncSetupError.Offline
    SyncError.TokenRevoked -> SyncSetupError.TokenRejected
    is SyncError.Http -> SyncSetupError.Http(code)
    is SyncError.InvalidResponse -> SyncSetupError.InvalidResponse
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
