package dev.benyamin.lethe.data.download

import androidx.annotation.Keep
import java.io.File

data class PreviewEntry(
    val youtubeId: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val playlistIndex: Int?,
    val inLibrary: Boolean = false,
)

data class DownloadPreview(
    val kind: PreviewKind,
    val id: String,
    val title: String,
    val channel: String,
    val durationMs: Long,
    val thumbnailUrl: String?,
    val entries: List<PreviewEntry>,
    val skippedUnavailable: Int,
)

sealed interface PreviewResult {
    data class Success(val preview: DownloadPreview) : PreviewResult
    data class Failure(val error: DownloadErrorKind) : PreviewResult
}

@Keep
class EngineCallbacks(
    private val progress: (percent: Int, etaSeconds: Long?) -> Unit,
    private val cancelled: () -> Boolean,
) {
    fun onProgress(percent: Int, etaSeconds: Long?) = progress(percent, etaSeconds)

    fun isCancelled(): Boolean = cancelled()
}

data class EngineDownload(
    val file: File,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val thumbnailUrl: String?,
    val uploadYear: Int?,
)

interface PreviewEngine {
    suspend fun fetch(url: String): PreviewResult
}

interface TrackDownloadEngine {
    suspend fun download(
        link: ValidYouTubeLink,
        entry: PreviewEntry,
        workingDir: File,
        callbacks: EngineCallbacks,
    ): EngineDownload
}

interface AudioConverter {
    suspend fun convert(
        input: File,
        format: DownloadFormat,
        durationMs: Long,
        workingDir: File,
        onProgress: (Int) -> Unit,
    ): File
}
