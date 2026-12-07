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
import dev.benyamin.lethe.data.db.dao.PlayEventDao
import dev.benyamin.lethe.work.StatsExportWorker
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

enum class StatsExportFormat(val wire: String) {
    Json(StatsExportWorker.FORMAT_JSON),
    Csv(StatsExportWorker.FORMAT_CSV),
}

data class StatsExportJobState(
    val running: Boolean = false,
    val exported: Int = 0,
    val finished: Boolean = false,
    val failed: Boolean = false,
)

data class StatsDataUiState(
    val eventCount: Int = 0,
    val json: StatsExportJobState = StatsExportJobState(),
    val csv: StatsExportJobState = StatsExportJobState(),
)

@HiltViewModel
class StatsDataViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    playEventDao: PlayEventDao,
) : ViewModel() {

    private val workManager = WorkManager.getInstance(context)

    val state: StateFlow<StatsDataUiState> = combine(
        workManager.getWorkInfosForUniqueWorkFlow(StatsExportWorker.uniqueName(StatsExportWorker.FORMAT_JSON)),
        workManager.getWorkInfosForUniqueWorkFlow(StatsExportWorker.uniqueName(StatsExportWorker.FORMAT_CSV)),
        playEventDao.observeCount(),
    ) { json, csv, eventCount ->
        StatsDataUiState(
            eventCount = eventCount,
            json = json.toJobState(),
            csv = csv.toJobState(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StatsDataUiState(),
    )

    fun startExport(format: StatsExportFormat, treeUri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        workManager.enqueueUniqueWork(
            StatsExportWorker.uniqueName(format.wire),
            ExistingWorkPolicy.REPLACE,
            StatsExportWorker.request(treeUri, format.wire),
        )
    }
}

private fun List<WorkInfo>.toJobState(): StatsExportJobState {
    val info = maxByOrNull { it.generation } ?: return StatsExportJobState()
    return when (info.state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> StatsExportJobState(running = true)
        WorkInfo.State.RUNNING -> StatsExportJobState(
            running = true,
            exported = info.progress.getInt(StatsExportWorker.KEY_EXPORTED, 0),
        )
        WorkInfo.State.SUCCEEDED -> StatsExportJobState(
            exported = info.outputData.getInt(StatsExportWorker.KEY_EXPORTED, 0),
            finished = true,
        )
        WorkInfo.State.FAILED -> StatsExportJobState(failed = true)
        WorkInfo.State.CANCELLED -> StatsExportJobState()
    }
}
