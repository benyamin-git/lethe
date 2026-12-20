package dev.benyamin.lethe.data.backup

import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import kotlinx.serialization.Serializable

const val APP_DATA_FORMAT = "lethe-app-data"
const val APP_DATA_VERSION = 3

/** The only metadata a person needs to understand an archive at a glance. */
@Serializable
data class ArchiveManifest(
    val format: String = APP_DATA_FORMAT,
    val version: Int = APP_DATA_VERSION,
    val exportedAt: String,
    val appVersion: String,
    val deviceName: String,
)

@Serializable
data class ArchiveTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val year: Int? = null,
    val trackNo: Int? = null,
    val discNo: Int? = null,
    val genre: String? = null,
    val composer: String? = null,
    val comment: String? = null,
    val durationMs: Long,
    val format: String,
    val sampleRate: Int? = null,
    val channels: Int? = null,
    val bitRate: Int? = null,
    val relativePath: String,
    val fileSize: Long,
    val blobHash: String? = null,
    val artworkHash: String? = null,
    val importedAt: Long,
    val addedAt: Long,
    val updatedAt: Long,
    val lastPlayedAt: Long? = null,
    val baseRevision: Long? = null,
    val dirty: Boolean,
    val deletedAt: Long? = null,
    val downloadHash: String? = null,
    val favourite: Boolean = false,
    val youtubeId: String? = null,
)

@Serializable
data class ArchivePlaylist(
    val id: String,
    val name: String,
    val description: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val baseRevision: Long? = null,
    val dirty: Boolean,
    val deletedAt: Long? = null,
    val items: List<ArchivePlaylistItem> = emptyList(),
)

@Serializable
data class ArchivePlaylistItem(
    val id: String,
    val trackId: String,
    val position: Double,
    val addedAt: Long,
)

@Serializable
data class ArchivePlayEvent(
    val id: String,
    val trackId: String,
    val deviceId: String,
    val playedAtUtc: Long,
    val offsetMinutes: Int,
    val durationMs: Long,
    val listenedMs: Long,
    val completed: Boolean,
    val skipped: Boolean,
    val titleSnapshot: String,
    val artistSnapshot: String,
    val albumSnapshot: String,
    val genreSnapshot: String? = null,
    val artworkHashSnapshot: String? = null,
    val createdAt: Long,
    val synced: Boolean,
)

/**
 * Preferences stay tagged with their original type so a restore can rebuild
 * the same DataStore entries instead of guessing from a bare JSON value.
 */
@Serializable
data class ArchivePreference(
    val key: String,
    val type: String,
    val value: String,
)

/**
 * Keys that belong to one installation, never to a portable archive. The sync
 * store is a separate DataStore, so this is defence for archives written by
 * older builds or by a future key layout.
 */
internal val DEVICE_LOCAL_SETTING_KEYS = setOf(
    "server_config",
    "auth_revoked",
    "insecure_http_acknowledged",
    "sync_token",
    "token",
    "device_id",
)

internal fun List<ArchivePreference>.portableSettings(): List<ArchivePreference> =
    filterNot { preference -> preference.key in DEVICE_LOCAL_SETTING_KEYS }

internal fun ArchivePreference.isValidForRestore(): Boolean = when (type) {
    "boolean" -> value.toBooleanStrictOrNull() != null
    "int" -> value.toIntOrNull() != null
    "long" -> value.toLongOrNull() != null
    "float" -> value.toFloatOrNull() != null
    "double" -> value.toDoubleOrNull() != null
    "string" -> true
    "string_set" -> runCatching {
        kotlinx.serialization.json.Json.decodeFromString<Set<String>>(value)
    }.isSuccess
    else -> false
}

/** Everything the archive writes and reads, independent of Android. */
data class ArchiveSnapshot(
    val tracks: List<TrackEntity> = emptyList(),
    val playlists: List<PlaylistEntity> = emptyList(),
    val playlistItems: List<PlaylistItemEntity> = emptyList(),
    val playEvents: List<PlayEventEntity> = emptyList(),
    val settings: List<ArchivePreference> = emptyList(),
)

/** The background lines behind [AppDataArchive], kept fake-friendly for tests. */
interface ArchiveStore {

    suspend fun snapshot(): ArchiveSnapshot

    suspend fun deviceName(): String

    /**
     * Returns the absolute path when a file for [relativePath] already exists
     * on this device with the archived size, or an empty string.
     */
    suspend fun audioFilePath(relativePath: String, fileSize: Long): String

    suspend fun replace(snapshot: ArchiveSnapshot)

    suspend fun readArtwork(hash: String): ByteArray?

    suspend fun writeArtwork(hash: String, bytes: ByteArray)
}

enum class RestoreRejection {
    Format,
    Version,
    Corrupt,
}

sealed interface RestoreResult {
    data class Success(
        val tracks: Int,
        val playlists: Int,
        val playEvents: Int,
        val artwork: Int,
    ) : RestoreResult

    data class Rejected(val reason: RestoreRejection) : RestoreResult

    data class Failed(val message: String?) : RestoreResult
}

data class RestorePreview(
    val manifest: ArchiveManifest,
    val tracks: Int,
    val playlists: Int,
    val playEvents: Int,
    val artwork: Int,
)

data class ArchiveExportSummary(
    val tracks: Int,
    val playlists: Int,
    val playEvents: Int,
    val artwork: Int,
)

class ArchiveRejected(val reason: RestoreRejection) : Exception(reason.name)

internal fun TrackEntity.toArchive(): ArchiveTrack = ArchiveTrack(
    id = id,
    title = title,
    artist = artist,
    album = album,
    albumArtist = albumArtist,
    year = year,
    trackNo = trackNo,
    discNo = discNo,
    genre = genre,
    composer = composer,
    comment = comment,
    durationMs = durationMs,
    format = format,
    sampleRate = sampleRate,
    channels = channels,
    bitRate = bitRate,
    relativePath = relativePath,
    fileSize = fileSize,
    blobHash = blobHash,
    artworkHash = artworkHash,
    importedAt = importedAt,
    addedAt = addedAt,
    updatedAt = updatedAt,
    lastPlayedAt = lastPlayedAt,
    baseRevision = baseRevision,
    dirty = dirty,
    deletedAt = deletedAt,
    downloadHash = downloadHash,
    favourite = favourite,
    youtubeId = youtubeId,
)

/**
 * Audio itself is never archived. An existing local file keeps playing after a
 * restore; anything else becomes a normal missing track, so the mirror can pull
 * its canonical blob back when a server is configured.
 */
internal fun ArchiveTrack.toEntity(filePath: String): TrackEntity = TrackEntity(
    id = id,
    title = title,
    artist = artist,
    album = album,
    albumArtist = albumArtist,
    year = year,
    trackNo = trackNo,
    discNo = discNo,
    genre = genre,
    composer = composer,
    comment = comment,
    durationMs = durationMs,
    format = format,
    sampleRate = sampleRate,
    channels = channels,
    bitRate = bitRate,
    relativePath = relativePath,
    filePath = filePath,
    fileSize = fileSize,
    blobHash = blobHash,
    artworkHash = artworkHash,
    importedAt = importedAt,
    addedAt = addedAt,
    updatedAt = updatedAt,
    lastPlayedAt = lastPlayedAt,
    baseRevision = baseRevision,
    dirty = dirty,
    deletedAt = deletedAt,
    downloadHash = downloadHash,
    favourite = favourite,
    youtubeId = youtubeId,
)

internal fun PlaylistEntity.toArchive(
    items: List<PlaylistItemEntity>,
): ArchivePlaylist = ArchivePlaylist(
    id = id,
    name = name,
    description = description,
    createdAt = createdAt,
    updatedAt = updatedAt,
    baseRevision = baseRevision,
    dirty = dirty,
    deletedAt = deletedAt,
    items = items
        .sortedWith(compareBy({ item -> item.position }, { item -> item.id }))
        .map { item ->
            ArchivePlaylistItem(
                id = item.id,
                trackId = item.trackId,
                position = item.position,
                addedAt = item.addedAt,
            )
        },
)

internal fun ArchivePlaylist.toEntity(): PlaylistEntity = PlaylistEntity(
    id = id,
    name = name,
    description = description,
    createdAt = createdAt,
    updatedAt = updatedAt,
    baseRevision = baseRevision,
    dirty = dirty,
    deletedAt = deletedAt,
)

internal fun ArchivePlaylist.toItemEntities(): List<PlaylistItemEntity> = items.map { item ->
    PlaylistItemEntity(
        id = item.id,
        playlistId = id,
        trackId = item.trackId,
        position = item.position,
        addedAt = item.addedAt,
    )
}

internal fun PlayEventEntity.toArchive(): ArchivePlayEvent = ArchivePlayEvent(
    id = id,
    trackId = trackId,
    deviceId = deviceId,
    playedAtUtc = playedAtUtc,
    offsetMinutes = offsetMinutes,
    durationMs = durationMs,
    listenedMs = listenedMs,
    completed = completed,
    skipped = skipped,
    titleSnapshot = titleSnapshot,
    artistSnapshot = artistSnapshot,
    albumSnapshot = albumSnapshot,
    genreSnapshot = genreSnapshot,
    artworkHashSnapshot = artworkHashSnapshot,
    createdAt = createdAt,
    synced = synced,
)

internal fun ArchivePlayEvent.toEntity(): PlayEventEntity = PlayEventEntity(
    id = id,
    trackId = trackId,
    deviceId = deviceId,
    playedAtUtc = playedAtUtc,
    offsetMinutes = offsetMinutes,
    durationMs = durationMs,
    listenedMs = listenedMs,
    completed = completed,
    skipped = skipped,
    titleSnapshot = titleSnapshot,
    artistSnapshot = artistSnapshot,
    albumSnapshot = albumSnapshot,
    genreSnapshot = genreSnapshot,
    artworkHashSnapshot = artworkHashSnapshot,
    createdAt = createdAt,
    synced = synced,
)
