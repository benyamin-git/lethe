package dev.benyamin.lethe.data.download

enum class DownloadFormat(val wireName: String) {
    Mp3("mp3"),
    M4a("m4a"),
    Opus("opus"),
    Original("original"),
    ;

    companion object {
        fun fromWire(value: String?): DownloadFormat? =
            entries.firstOrNull { format -> format.wireName == value }
    }
}

data class DownloadOptions(
    val format: DownloadFormat = DownloadFormat.Mp3,
    val embedTags: Boolean = true,
)

enum class DownloadItemStatus(val wireName: String) {
    Queued("Queued"),
    Downloading("Downloading"),
    Converting("Converting"),
    Importing("Importing"),
    Completed("Completed"),
    Failed("Failed"),
    ;

    companion object {
        fun fromWire(value: String?): DownloadItemStatus? =
            entries.firstOrNull { status -> status.wireName == value }
    }
}

enum class DownloadErrorKind(val wireName: String) {
    Offline("Offline"),
    InvalidLink("InvalidLink"),
    Unavailable("Unavailable"),
    EmptyPlaylist("EmptyPlaylist"),
    AllInLibrary("AllInLibrary"),
    Extraction("Extraction"),
    Conversion("Conversion"),
    Storage("Storage"),
    Duplicate("Duplicate"),
    Unknown("Unknown"),
    ;

    companion object {
        fun fromWire(value: String?): DownloadErrorKind? =
            entries.firstOrNull { kind -> kind.wireName == value }
    }
}

enum class PreviewKind(val wireName: String) {
    Video("video"),
    Playlist("playlist"),
    ;

    companion object {
        fun fromWire(value: String?): PreviewKind? =
            entries.firstOrNull { kind -> kind.wireName == value }
    }
}

class DownloadFailureException(
    val kind: DownloadErrorKind,
    cause: Throwable? = null,
) : Exception(kind.wireName, cause)
