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
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.work.ExportLibraryWorker
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class ExportSummary(
    val exported: Int,
    val failed: Int,
)

data class LibraryDataUiState(
    val trackCount: Int = 0,
    val running: Boolean = false,
    val exported: Int = 0,
    val summary: ExportSummary? = null,
    val failed: Boolean = false,
)

@HiltViewModel
class LibraryDataViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    trackDao: TrackDao,
) : ViewModel() {

    private val workManager = WorkManager.getInstance(context)

    val state: StateFlow<LibraryDataUiState> = combine(
        workManager.getWorkInfosForUniqueWorkFlow(ExportLibraryWorker.UNIQUE_NAME),
        trackDao.observeCount(),
    ) { workInfos, trackCount ->
        workInfos.firstOrNull().toUiState(trackCount)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryDataUiState(),
    )

    fun startExport(treeUri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        workManager.enqueueUniqueWork(
            ExportLibraryWorker.UNIQUE_NAME,
            ExistingWorkPolicy.REPLACE,
            ExportLibraryWorker.request(treeUri),
        )
    }
}

private fun WorkInfo?.toUiState(trackCount: Int): LibraryDataUiState {
    val base = LibraryDataUiState(trackCount = trackCount)
    if (this == null) {
        return base
    }
    return when (state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> base.copy(running = true)
        WorkInfo.State.RUNNING -> base.copy(
            running = true,
            exported = progress.getInt(ExportLibraryWorker.KEY_EXPORTED, 0),
        )
        WorkInfo.State.SUCCEEDED -> base.copy(
            summary = ExportSummary(
                exported = outputData.getInt(ExportLibraryWorker.KEY_EXPORTED, 0),
                failed = outputData.getInt(ExportLibraryWorker.KEY_FAILED, 0),
            ),
        )
        WorkInfo.State.FAILED -> base.copy(failed = true)
        WorkInfo.State.CANCELLED -> base
    }
}
