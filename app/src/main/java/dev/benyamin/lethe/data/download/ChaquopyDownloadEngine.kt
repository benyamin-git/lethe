package dev.benyamin.lethe.data.download

import android.content.Context
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val responseJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

@Serializable
private data class PreviewResponse(
    val ok: Boolean = false,
    val kind: String? = null,
    val id: String? = null,
    val title: String? = null,
    val channel: String? = null,
    @SerialName("duration_ms") val durationMs: Long = 0,
    @SerialName("thumbnail_url") val thumbnailUrl: String? = null,
    val entries: List<PreviewEntryResponse> = emptyList(),
    @SerialName("skipped_unavailable") val skippedUnavailable: Int = 0,
    val error: String? = null,
)

@Serializable
private data class PreviewEntryResponse(
    @SerialName("youtube_id") val youtubeId: String = "",
    val title: String = "",
    val artist: String = "",
    @SerialName("duration_ms") val durationMs: Long = 0,
    @SerialName("playlist_index") val playlistIndex: Int? = null,
)

@Serializable
private data class DownloadResponse(
    val ok: Boolean = false,
    val file: String? = null,
    val title: String? = null,
    val artist: String? = null,
    @SerialName("duration_ms") val durationMs: Long = 0,
    @SerialName("thumbnail_url") val thumbnailUrl: String? = null,
    @SerialName("upload_year") val uploadYear: Int? = null,
    val error: String? = null,
)

internal sealed interface DownloadParseResult {
    data class Success(val download: EngineDownload) : DownloadParseResult
    data class Failure(val error: DownloadErrorKind) : DownloadParseResult
    data object Cancelled : DownloadParseResult
}

internal fun parsePreviewJson(raw: String): PreviewResult {
    val response = try {
        responseJson.decodeFromString<PreviewResponse>(raw)
    } catch (_: Exception) {
        return PreviewResult.Failure(DownloadErrorKind.Extraction)
    }
    if (!response.ok) {
        return PreviewResult.Failure(previewError(response.error))
    }
    val kind = PreviewKind.fromWire(response.kind)
        ?: return PreviewResult.Failure(DownloadErrorKind.Extraction)
    val id = response.id?.takeIf { it.isNotBlank() }
        ?: return PreviewResult.Failure(DownloadErrorKind.Extraction)
    val entries = ArrayList<PreviewEntry>(response.entries.size)
    for (entry in response.entries) {
        if (entry.youtubeId.isBlank()) {
            return PreviewResult.Failure(DownloadErrorKind.Extraction)
        }
        entries += PreviewEntry(
            youtubeId = entry.youtubeId,
            title = entry.title,
            artist = entry.artist,
            durationMs = entry.durationMs.coerceAtLeast(0),
            playlistIndex = entry.playlistIndex,
        )
    }
    if (entries.isEmpty()) {
        return PreviewResult.Failure(
            if (kind == PreviewKind.Playlist) {
                DownloadErrorKind.EmptyPlaylist
            } else {
                DownloadErrorKind.Extraction
            },
        )
    }
    return PreviewResult.Success(
        DownloadPreview(
            kind = kind,
            id = id,
            title = response.title.orEmpty(),
            channel = response.channel.orEmpty(),
            durationMs = response.durationMs.coerceAtLeast(0),
            thumbnailUrl = response.thumbnailUrl,
            entries = entries,
            skippedUnavailable = response.skippedUnavailable.coerceAtLeast(0),
        ),
    )
}

internal fun parseDownloadJson(raw: String): DownloadParseResult {
    val response = try {
        responseJson.decodeFromString<DownloadResponse>(raw)
    } catch (_: Exception) {
        return DownloadParseResult.Failure(DownloadErrorKind.Extraction)
    }
    if (!response.ok) {
        return when (response.error) {
            "cancelled" -> DownloadParseResult.Cancelled
            "offline" -> DownloadParseResult.Failure(DownloadErrorKind.Offline)
            "unavailable" -> DownloadParseResult.Failure(DownloadErrorKind.Unavailable)
            "storage" -> DownloadParseResult.Failure(DownloadErrorKind.Storage)
            else -> DownloadParseResult.Failure(DownloadErrorKind.Extraction)
        }
    }
    val file = response.file?.takeIf { it.isNotBlank() }
        ?: return DownloadParseResult.Failure(DownloadErrorKind.Extraction)
    return DownloadParseResult.Success(
        EngineDownload(
            file = File(file),
            title = response.title.orEmpty(),
            artist = response.artist.orEmpty(),
            durationMs = response.durationMs.coerceAtLeast(0),
            thumbnailUrl = response.thumbnailUrl,
            uploadYear = response.uploadYear,
        ),
    )
}

private fun previewError(error: String?): DownloadErrorKind = when (error) {
    "offline" -> DownloadErrorKind.Offline
    "invalid" -> DownloadErrorKind.InvalidLink
    "unavailable" -> DownloadErrorKind.Unavailable
    "empty_playlist" -> DownloadErrorKind.EmptyPlaylist
    "storage" -> DownloadErrorKind.Storage
    else -> DownloadErrorKind.Extraction
}

@Singleton
class ChaquopyDownloadEngine @Inject constructor(
    @ApplicationContext private val context: Context,
) : PreviewEngine, TrackDownloadEngine {

    override suspend fun fetch(url: String): PreviewResult = withContext(Dispatchers.IO) {
        try {
            ensurePythonStarted()
            val raw = module()
                .callAttr("fetch_preview", url, jsRuntimePath())
                .toString()
            parsePreviewJson(raw)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            PreviewResult.Failure(
                when {
                    looksOffline(error) -> DownloadErrorKind.Offline
                    looksStorage(error) -> DownloadErrorKind.Storage
                    else -> DownloadErrorKind.Extraction
                },
            )
        }
    }

    override suspend fun download(
        link: ValidYouTubeLink,
        entry: PreviewEntry,
        workingDir: File,
        callbacks: EngineCallbacks,
    ): EngineDownload = withContext(Dispatchers.IO) {
        try {
            ensurePythonStarted()
            val sourceUrl = if (link is ValidYouTubeLink.Video) {
                link.url
            } else {
                "https://www.youtube.com/watch?v=${entry.youtubeId}"
            }
            val raw = module()
                .callAttr(
                    "download_audio",
                    sourceUrl,
                    entry.youtubeId,
                    workingDir.absolutePath,
                    jsRuntimePath(),
                    callbacks,
                )
                .toString()
            when (val parsed = parseDownloadJson(raw)) {
                is DownloadParseResult.Success -> {
                    val download = parsed.download
                    if (!download.file.isFile) {
                        throw DownloadFailureException(DownloadErrorKind.Extraction)
                    }
                    val canonical = download.file.canonicalFile
                    val root = workingDir.canonicalFile
                    if (!canonical.path.startsWith(root.path + File.separator)) {
                        throw DownloadFailureException(DownloadErrorKind.Extraction)
                    }
                    download.copy(
                        file = canonical,
                        title = download.title.ifBlank { entry.title },
                        artist = download.artist.ifBlank { entry.artist },
                        durationMs = download.durationMs.takeIf { it > 0 } ?: entry.durationMs,
                    )
                }
                DownloadParseResult.Cancelled -> throw CancellationException("Download cancelled")
                is DownloadParseResult.Failure -> {
                    throw DownloadFailureException(parsed.error)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: DownloadFailureException) {
            throw failure
        } catch (error: Exception) {
            throw DownloadFailureException(
                when {
                    looksOffline(error) -> DownloadErrorKind.Offline
                    looksStorage(error) -> DownloadErrorKind.Storage
                    else -> DownloadErrorKind.Extraction
                },
                error,
            )
        }
    }

    private fun ensurePythonStarted() {
        if (Python.isStarted()) {
            return
        }
        synchronized(this) {
            if (!Python.isStarted()) {
                Python.start(AndroidPlatform(context))
            }
        }
    }

    private fun module() = Python.getInstance().getModule("lethe_downloader")

    private fun jsRuntimePath(): String =
        File(context.applicationInfo.nativeLibraryDir, "libqjs.so").absolutePath

    private fun looksOffline(error: Throwable): Boolean {
        var current: Throwable? = error
        val seen = HashSet<Throwable>()
        while (current != null && seen.add(current)) {
            if (
                current is ConnectException ||
                current is UnknownHostException ||
                current is SocketTimeoutException ||
                current is NoRouteToHostException
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private fun looksStorage(error: Throwable): Boolean {
        var current: Throwable? = error
        val seen = HashSet<Throwable>()
        while (current != null && seen.add(current)) {
            if (isStorageFailureText(current.message.orEmpty())) {
                return true
            }
            current = current.cause
        }
        return false
    }
}
