package dev.benyamin.lethe.ui.download

import dev.benyamin.lethe.data.download.DownloadErrorKind
import dev.benyamin.lethe.data.download.DownloadFormat
import dev.benyamin.lethe.data.download.DownloadItemStatus
import dev.benyamin.lethe.data.download.DownloadOptions
import dev.benyamin.lethe.data.download.PreviewKind

data class DownloadUiState(
    val link: String = "",
    val fetch: DownloadFetchUi = DownloadFetchUi.Idle,
    val options: DownloadOptions = DownloadOptions(),
    val optionsExpanded: Boolean = false,
    val active: List<DownloadItemUi> = emptyList(),
    val activeSummary: ActiveBatchUi? = null,
    val completionSummary: CompletionBatchUi? = null,
    val recent: List<RecentDownloadUi> = emptyList(),
)

sealed interface DownloadFetchUi {
    data object Idle : DownloadFetchUi
    data object Fetching : DownloadFetchUi
    data class Preview(val preview: PreviewUi) : DownloadFetchUi
    data class Error(val error: DownloadErrorKind) : DownloadFetchUi
}

data class PreviewUi(
    val kind: PreviewKind,
    val title: String,
    val channel: String,
    val thumbnailUrl: String?,
    val totalDurationMs: Long,
    val skippedUnavailable: Int,
    val expanded: Boolean,
    val entries: List<PreviewEntryUi>,
    val selectedCount: Int,
    val inLibraryCount: Int,
)

data class PreviewEntryUi(
    val youtubeId: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val playlistIndex: Int?,
    val inLibrary: Boolean,
    val selected: Boolean,
)

data class DownloadItemUi(
    val id: String,
    val youtubeId: String,
    val title: String,
    val artist: String,
    val status: DownloadItemStatus,
    val progress: Int,
    val etaSeconds: Long?,
    val error: DownloadErrorKind?,
)

data class ActiveBatchUi(
    val total: Int,
    val done: Int,
    val queued: Int,
    val progress: Int,
    val etaSeconds: Long? = null,
)

data class CompletionBatchUi(
    val tracksAdded: Int,
    val title: String,
    val embedTags: Boolean,
)

data class RecentDownloadUi(
    val id: String,
    val trackId: String,
    val title: String,
    val artist: String,
    val artworkHash: String?,
    val completedAt: Long,
)

data class DownloadActions(
    val back: () -> Unit = {},
    val setLink: (String) -> Unit = {},
    val fetch: () -> Unit = {},
    val retryFetch: () -> Unit = {},
    val clearLink: () -> Unit = {},
    val toggleOptions: () -> Unit = {},
    val setFormat: (DownloadFormat) -> Unit = {},
    val setEmbedTags: (Boolean) -> Unit = {},
    val toggleExpanded: () -> Unit = {},
    val toggleEntry: (String) -> Unit = {},
    val toggleSelectAll: () -> Unit = {},
    val startDownload: () -> Unit = {},
    val cancelItem: (String) -> Unit = {},
    val retryItem: (String) -> Unit = {},
    val cancelAll: () -> Unit = {},
    val clearRecent: () -> Unit = {},
)
