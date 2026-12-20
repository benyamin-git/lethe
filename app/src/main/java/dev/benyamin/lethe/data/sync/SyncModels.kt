package dev.benyamin.lethe.data.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class ServerStatus(
    val tracks: Int,
    val playlists: Int,
    @SerialName("play_events") val playEvents: Int,
    val devices: Int,
    @SerialName("storage_used_bytes") val storageUsedBytes: Long,
    @SerialName("quota_bytes") val quotaBytes: Long? = null,
    val revision: Long,
)

/** Response for `GET /version`, which does not require a device token. */
@Serializable
data class ServerVersion(
    val version: String,
    val api: String? = null,
)

@Serializable
enum class EntityType {
    @SerialName("track")
    Track,

    @SerialName("playlist")
    Playlist,

    @SerialName("play_event")
    PlayEvent,
}

/** The snake_case value used by the server's JSON and conflict rows. */
val EntityType.wireName: String
    get() = when (this) {
        EntityType.Track -> "track"
        EntityType.Playlist -> "playlist"
        EntityType.PlayEvent -> "play_event"
    }

@Serializable
enum class MutationOp {
    @SerialName("upsert")
    Upsert,

    @SerialName("delete")
    Delete,

    @SerialName("restore")
    Restore,

    @SerialName("merge")
    Merge,
}

@Serializable
data class TrackPayload(
    val title: String,
    val artist: String,
    val album: String,
    @SerialName("album_artist") val albumArtist: String,
    val year: Int? = null,
    @SerialName("track_no") val trackNo: Int? = null,
    @SerialName("disc_no") val discNo: Int? = null,
    val genre: String? = null,
    val composer: String? = null,
    val comment: String? = null,
    @SerialName("duration_ms") val durationMs: Long,
    val format: String,
    @SerialName("sample_rate") val sampleRate: Int? = null,
    val channels: Int? = null,
    @SerialName("bit_rate") val bitRate: Int? = null,
    @SerialName("relative_path") val relativePath: String,
    @SerialName("file_size") val fileSize: Long,
    @SerialName("blob_hash") val blobHash: String? = null,
    @SerialName("artwork_hash") val artworkHash: String? = null,
    @SerialName("favourite") val favourite: Boolean = false,
    @SerialName("youtube_id") val youtubeId: String? = null,
)

@Serializable
data class PlaylistItemPayload(
    val id: String,
    @SerialName("track_id") val trackId: String,
    val position: Double,
)

@Serializable
data class MergePayload(
    @SerialName("loser_id") val loserId: String,
    @SerialName("loser_revision") val loserRevision: Long,
    val track: TrackPayload,
)

@Serializable
data class PlaylistPayload(
    val name: String,
    val description: String? = null,
    val items: List<PlaylistItemPayload>,
)

@Serializable
data class PlayEventPayload(
    @SerialName("track_id") val trackId: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("played_at") val playedAt: String,
    @SerialName("offset_minutes") val offsetMinutes: Int,
    @SerialName("duration_ms") val durationMs: Long,
    @SerialName("listened_ms") val listenedMs: Long,
    val completed: Boolean,
    val skipped: Boolean,
    @SerialName("title_snapshot") val titleSnapshot: String,
    @SerialName("artist_snapshot") val artistSnapshot: String,
    @SerialName("album_snapshot") val albumSnapshot: String,
    @SerialName("genre_snapshot") val genreSnapshot: String? = null,
    @SerialName("artwork_hash_snapshot") val artworkHashSnapshot: String? = null,
)

@Serializable
data class Change(
    @SerialName("entity_type") val entityType: EntityType,
    @SerialName("entity_id") val entityId: String,
    val revision: Long,
    val deleted: Boolean = false,
    val track: TrackPayload? = null,
    val playlist: PlaylistPayload? = null,
    @SerialName("play_event") val playEvent: PlayEventPayload? = null,
)

@Serializable
data class PullResponse(
    val changes: List<Change>,
    @SerialName("next_cursor") val nextCursor: Long,
    @SerialName("has_more") val hasMore: Boolean,
)

@Serializable
data class Mutation(
    @SerialName("mutation_id") val mutationId: String,
    @SerialName("entity_type") val entityType: EntityType,
    @SerialName("entity_id") val entityId: String,
    val op: MutationOp,
    @SerialName("base_revision") val baseRevision: Long? = null,
    val payload: JsonElement? = null,
)

@Serializable
data class PushRequest(
    val mutations: List<Mutation>,
)

@Serializable
enum class MutationStatus {
    @SerialName("applied")
    Applied,

    @SerialName("conflict")
    Conflict,

    @SerialName("error")
    Error,
}

@Serializable
data class MutationResult(
    @SerialName("mutation_id") val mutationId: String,
    val status: MutationStatus,
    val revision: Long? = null,
    val current: Change? = null,
    val error: String? = null,
)

@Serializable
data class PushResponse(
    val results: List<MutationResult>,
)

sealed interface TestResult {
    data class Success(val status: ServerStatus) : TestResult
    data class Failure(val error: SyncError) : TestResult
}
