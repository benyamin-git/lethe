package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.data.db.entity.ConflictEntity
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement

enum class ConflictType { Track, Playlist }

enum class FieldChoice { Mine, Server }

data class FieldConflictUi(
    val field: String,
    val mine: String?,
    val server: String?,
)

/** Ordered track titles for the two playlist item lists. */
data class PlaylistOrderConflict(
    val mine: List<String>,
    val server: List<String>,
)

data class ConflictUi(
    val id: String,
    val type: ConflictType,
    val title: String,
    val fields: List<FieldConflictUi>,
    val playlistOrder: PlaylistOrderConflict?,
    val mineDeleted: Boolean,
    val serverDeleted: Boolean,
    val createdAt: Long,
)

sealed interface Resolution {
    data class PerField(val choices: Map<String, FieldChoice>) : Resolution
    data object KeepAllMine : Resolution
    data object KeepAllServer : Resolution
    data class KeepOrder(val choice: FieldChoice) : Resolution
    data object RestoreTrack : Resolution
    data object ConfirmDeletion : Resolution
}

sealed interface ResolutionResult {
    data object Resolved : ResolutionResult
    data object Missing : ResolutionResult
    data object Stale : ResolutionResult
    data class Failure(val error: SyncError) : ResolutionResult
}

/** Decoded sides of one conflict row, shared by the inbox and the resolver. */
internal data class ParsedConflict(
    val entity: ConflictEntity,
    val mine: Mutation,
    val server: Change?,
) {
    val mineTrack: TrackPayload? = mine.payload?.let { payload ->
        runCatching { ConflictJson.decodeFromJsonElement<TrackPayload>(payload) }.getOrNull()
    }
    val minePlaylist: PlaylistPayload? = mine.payload?.let { payload ->
        runCatching { ConflictJson.decodeFromJsonElement<PlaylistPayload>(payload) }.getOrNull()
    }
    val serverTrack: TrackPayload? = server?.takeUnless { it.deleted }?.track
    val serverPlaylist: PlaylistPayload? = server?.takeUnless { it.deleted }?.playlist
}

private val ConflictJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

internal fun ConflictEntity.parse(): ParsedConflict? {
    val mutation = runCatching {
        ConflictJson.decodeFromString<Mutation>(mineJson)
    }.getOrNull() ?: return null
    val change = if (serverJson == "null") {
        null
    } else {
        runCatching { ConflictJson.decodeFromString<Change>(serverJson) }.getOrNull()
    }
    return ParsedConflict(entity = this, mine = mutation, server = change)
}
