package dev.benyamin.lethe.data.download

import dev.benyamin.lethe.data.library.LibraryPaths
import java.util.Locale

object DownloadPaths {

    fun relativePath(
        kind: PreviewKind,
        playlistTitle: String?,
        channel: String,
        playlistIndex: Int?,
        title: String,
        extension: String,
    ): String {
        val ext = extension.trimStart('.').lowercase(Locale.ROOT)
        return when (kind) {
            PreviewKind.Playlist -> {
                val folder = LibraryPaths.sanitizeSegment(
                    playlistTitle?.takeIf { it.isNotBlank() } ?: channel,
                )
                val index = playlistIndex?.takeIf { it > 0 } ?: 1
                val fileName = String.format(
                    Locale.ROOT,
                    "%02d - %s.%s",
                    index,
                    LibraryPaths.sanitizeSegment(title),
                    ext,
                )
                "Downloads/$folder/$fileName"
            }
            PreviewKind.Video -> {
                val folder = LibraryPaths.sanitizeSegment(channel.ifBlank { "YouTube" })
                "Downloads/$folder/${LibraryPaths.sanitizeSegment(title)}.$ext"
            }
        }
    }
}
