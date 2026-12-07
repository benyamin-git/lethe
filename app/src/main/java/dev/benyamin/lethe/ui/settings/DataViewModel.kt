package dev.benyamin.lethe.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.benyamin.lethe.data.backup.AppDataArchive
import dev.benyamin.lethe.data.backup.ArchiveFiles
import dev.benyamin.lethe.data.backup.ArchiveRejected
import dev.benyamin.lethe.data.backup.RestorePreview
import dev.benyamin.lethe.data.backup.RestoreRejection
import dev.benyamin.lethe.data.db.dao.PlayEventDao
import dev.benyamin.lethe.data.db.dao.PlaylistDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.work.BackupWorker
import dev.benyamin.lethe.work.RestoreWorker
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BackupJobState(
    val running: Boolean = false,
    val done: Boolean = false,
    val failed: Boolean = false,
    val fileName: String? = null,
    val tracks: Int = 0,
    val playlists: Int = 0,
    val events: Int = 0,
    val artwork: Int = 0,
    val processedArtwork: Int = 0,
    val totalArtwork: Int = 0,
)

data class RestoreJobState(
    val running: Boolean = false,
    val done: Boolean = false,
    val failed: Boolean = false,
    val rejection: RestoreRejection? = null,
    val tracks: Int = 0,
    val playlists: Int = 0,
    val events: Int = 0,
    val artwork: Int = 0,
    val processedArtwork: Int = 0,
    val totalArtwork: Int = 0,
)

data class DataUiState(
    val trackCount: Int = 0,
    val playlistCount: Int = 0,
    val playEventCount: Int = 0,
    val backup: BackupJobState = BackupJobState(),
    val restore: RestoreJobState = RestoreJobState(),
    val preview: RestorePreview? = null,
    val inspecting: Boolean = false,
    val previewRejection: RestoreRejection? = null,
)

data class DataActions(
    val back: () -> Unit,
    val export: (Uri) -> Unit,
    val inspect: (Uri) -> Unit,
    val confirmRestore: () -> Unit,
    val cancelRestore: () -> Unit,
)

@HiltViewModel
class DataViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    trackDao: TrackDao,
    playlistDao: PlaylistDao,
    playEventDao: PlayEventDao,
    private val archive: AppDataArchive,
    private val files: ArchiveFiles,
) : ViewModel() {

    private val workManager = WorkManager.getInstance(context)

    private val preview = MutableStateFlow<RestorePreview?>(null)
    private val inspecting = MutableStateFlow(false)
    private val previewRejection = MutableStateFlow<RestoreRejection?>(null)
    private var pendingUri: Uri? = null

    private val counts = combine(
        trackDao.observeCount(),
        playlistDao.observeAll().map { playlists -> playlists.size },
        playEventDao.observeCount(),
    ) { tracks, playlists, events ->
        Triple(tracks, playlists, events)
    }

    private val jobs = combine(
        workManager.getWorkInfosForUniqueWorkFlow(BackupWorker.UNIQUE_NAME),
        workManager.getWorkInfosForUniqueWorkFlow(RestoreWorker.UNIQUE_NAME),
    ) { backups, restores ->
        backups.toBackupState() to restores.toRestoreState()
    }

    private val previewState = combine(
        preview,
        inspecting,
        previewRejection,
    ) { ready, loading, rejection ->
        Triple(ready, loading, rejection)
    }

    val state: StateFlow<DataUiState> = combine(
        counts,
        jobs,
        previewState,
    ) { library, work, inspection ->
        DataUiState(
            trackCount = library.first,
            playlistCount = library.second,
            playEventCount = library.third,
            backup = work.first,
            restore = work.second,
            preview = inspection.first,
            inspecting = inspection.second,
            previewRejection = inspection.third,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DataUiState(),
    )

    fun startExport(treeUri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        workManager.enqueueUniqueWork(
            BackupWorker.UNIQUE_NAME,
            ExistingWorkPolicy.REPLACE,
            BackupWorker.request(treeUri),
        )
    }

    fun inspect(uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        pendingUri = uri
        preview.value = null
        previewRejection.value = null
        inspecting.value = true
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    files.open(uri).use { input -> archive.preview(input) }
                }
            }
            result
                .onSuccess { ready -> preview.value = ready }
                .onFailure { error ->
                    pendingUri = null
                    previewRejection.value =
                        (error as? ArchiveRejected)?.reason ?: RestoreRejection.Corrupt
                }
            inspecting.value = false
        }
    }

    fun confirmRestore() {
        val uri = pendingUri ?: return
        pendingUri = null
        preview.value = null
        previewRejection.value = null
        workManager.enqueueUniqueWork(
            RestoreWorker.UNIQUE_NAME,
            ExistingWorkPolicy.REPLACE,
            RestoreWorker.request(uri),
        )
    }

    fun cancelRestore() {
        pendingUri = null
        preview.value = null
    }
}

private fun List<WorkInfo>.toBackupState(): BackupJobState {
    val info = maxByOrNull { it.generation } ?: return BackupJobState()
    return when (info.state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> BackupJobState(running = true)
        WorkInfo.State.RUNNING -> BackupJobState(
            running = true,
            processedArtwork = info.progress.getInt(BackupWorker.KEY_DONE, 0),
            totalArtwork = info.progress.getInt(BackupWorker.KEY_TOTAL, 0),
        )
        WorkInfo.State.SUCCEEDED -> BackupJobState(
            done = true,
            fileName = info.outputData.getString(BackupWorker.KEY_FILE_NAME),
            tracks = info.outputData.getInt(BackupWorker.KEY_TRACKS, 0),
            playlists = info.outputData.getInt(BackupWorker.KEY_PLAYLISTS, 0),
            events = info.outputData.getInt(BackupWorker.KEY_EVENTS, 0),
            artwork = info.outputData.getInt(BackupWorker.KEY_ARTWORK, 0),
        )
        WorkInfo.State.FAILED -> BackupJobState(failed = true)
        WorkInfo.State.CANCELLED -> BackupJobState()
    }
}

private fun List<WorkInfo>.toRestoreState(): RestoreJobState {
    val info = maxByOrNull { it.generation } ?: return RestoreJobState()
    return when (info.state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> RestoreJobState(running = true)
        WorkInfo.State.RUNNING -> RestoreJobState(
            running = true,
            processedArtwork = info.progress.getInt(RestoreWorker.KEY_DONE, 0),
            totalArtwork = info.progress.getInt(RestoreWorker.KEY_TOTAL, 0),
        )
        WorkInfo.State.SUCCEEDED -> RestoreJobState(
            done = true,
            tracks = info.outputData.getInt(RestoreWorker.KEY_TRACKS, 0),
            playlists = info.outputData.getInt(RestoreWorker.KEY_PLAYLISTS, 0),
            events = info.outputData.getInt(RestoreWorker.KEY_EVENTS, 0),
            artwork = info.outputData.getInt(RestoreWorker.KEY_ARTWORK, 0),
        )
        WorkInfo.State.FAILED -> RestoreJobState(
            failed = true,
            rejection = info.outputData.getString(RestoreWorker.KEY_REJECTION)
                ?.let { name -> runCatching { RestoreRejection.valueOf(name) }.getOrNull() },
        )
        WorkInfo.State.CANCELLED -> RestoreJobState()
    }
}
