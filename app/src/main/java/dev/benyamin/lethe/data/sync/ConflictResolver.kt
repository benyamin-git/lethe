package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.data.db.dao.ConflictDao
import dev.benyamin.lethe.data.db.dao.PlaylistDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.library.DeletionOrigin
import dev.benyamin.lethe.data.library.TrackDeletion
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.letheUuid5
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.encodeToJsonElement

/**
 * Applies an explicit user choice to one stored conflict and pushes the
 * resulting mutation against the revision the server reported. Keeping the
 * server side is applied locally without a push; keeping a side that the server
 * tombstoned restores the record first, because an upsert against a tombstone
 * is always a conflict.
 */
@Singleton
class ConflictResolver @Inject constructor(
    private val conflictDao: ConflictDao,
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    private val pusher: MutationPusher,
    private val deletion: TrackDeletion,
    private val mirror: MirrorTrigger,
    private val json: Json,
    private val clock: Clock,
) {

    suspend fun resolve(conflictId: String, resolution: Resolution): ResolutionResult {
        val entity = conflictDao.get(conflictId) ?: return ResolutionResult.Missing
        val parsed = entity.parse()
        if (parsed == null) {
            conflictDao.delete(conflictId)
            return ResolutionResult.Missing
        }
        return when (parsed.mine.entityType) {
            EntityType.Track -> resolveTrack(parsed, resolution)
            EntityType.Playlist -> resolvePlaylist(parsed, resolution)
            EntityType.PlayEvent -> {
                conflictDao.delete(conflictId)
                ResolutionResult.Missing
            }
        }
    }

    private suspend fun resolveTrack(
        parsed: ParsedConflict,
        resolution: Resolution,
    ): ResolutionResult {
        val mine = parsed.mineTrack
        val serverDeleted = parsed.server == null || parsed.server.deleted
        val mineDeleted = parsed.mine.op == MutationOp.Delete
        val base = parsed.entity.serverRevision

        return when {
            resolution == Resolution.KeepAllServer -> applyServerTrack(parsed)
            resolution == Resolution.ConfirmDeletion -> if (serverDeleted) {
                applyServerTrack(parsed)
            } else {
                pushTrackDelete(parsed, base)
            }
            mineDeleted -> when (resolution) {
                Resolution.KeepAllMine, Resolution.ConfirmDeletion ->
                    pushTrackDelete(parsed, base)
                else -> applyServerTrack(parsed)
            }
            mine == null -> {
                conflictDao.delete(parsed.entity.id)
                ResolutionResult.Missing
            }
            serverDeleted -> {
                val target = targetTrack(parsed, mine, resolution)
                    ?: return ResolutionResult.Missing
                restoreThenUpsertTrack(parsed, target, base)
            }
            else -> {
                val target = targetTrack(parsed, mine, resolution)
                    ?: return ResolutionResult.Missing
                pushTrackUpsert(parsed, target, base)
            }
        }
    }

    private fun targetTrack(
        parsed: ParsedConflict,
        mine: TrackPayload,
        resolution: Resolution,
    ): TrackPayload? {
        val server = parsed.serverTrack
        return when (resolution) {
            Resolution.KeepAllServer -> server?.copy(
                youtubeId = server.youtubeId ?: mine.youtubeId,
            )
            Resolution.KeepAllMine, Resolution.RestoreTrack -> mine.copy(
                youtubeId = mine.youtubeId ?: server?.youtubeId,
            )
            is Resolution.KeepOrder -> mine.copy(
                youtubeId = mine.youtubeId ?: server?.youtubeId,
            )
            is Resolution.PerField -> mergeTrack(mine, server, resolution.choices)
            Resolution.ConfirmDeletion -> null
        }
    }

    private fun mergeTrack(
        mine: TrackPayload,
        server: TrackPayload?,
        choices: Map<String, FieldChoice>,
    ): TrackPayload {
        if (server == null) {
            return mine
        }
        fun String.serverChosen(): Boolean = choices[this] == FieldChoice.Server

        var target = mine.copy(
            youtubeId = mine.youtubeId ?: server?.youtubeId,
            title = if ("title".serverChosen()) server.title else mine.title,
            artist = if ("artist".serverChosen()) server.artist else mine.artist,
            album = if ("album".serverChosen()) server.album else mine.album,
            albumArtist = if ("albumArtist".serverChosen()) {
                server.albumArtist
            } else {
                mine.albumArtist
            },
            year = if ("year".serverChosen()) server.year else mine.year,
            trackNo = if ("trackNo".serverChosen()) server.trackNo else mine.trackNo,
            discNo = if ("discNo".serverChosen()) server.discNo else mine.discNo,
            genre = if ("genre".serverChosen()) server.genre else mine.genre,
            composer = if ("composer".serverChosen()) server.composer else mine.composer,
            comment = if ("comment".serverChosen()) server.comment else mine.comment,
            artworkHash = if ("artworkHash".serverChosen()) {
                server.artworkHash
            } else {
                mine.artworkHash
            },
            favourite = if ("favourite".serverChosen()) server.favourite else mine.favourite,
        )
        if ("blobHash".serverChosen()) {
            target = target.copy(
                blobHash = server.blobHash,
                fileSize = server.fileSize,
                durationMs = server.durationMs,
                format = server.format,
                sampleRate = server.sampleRate,
                channels = server.channels,
                bitRate = server.bitRate,
                relativePath = server.relativePath,
            )
        }
        return target
    }

    private suspend fun restoreThenUpsertTrack(
        parsed: ParsedConflict,
        target: TrackPayload,
        base: Long,
    ): ResolutionResult = when (val step = push(parsed, MutationOp.Restore, null, base)) {
        is Step.Applied -> {
            // A later retry should resume with the upsert instead of restoring
            // a record that is already live again.
            conflictDao.insert(
                parsed.entity.copy(
                    serverJson = json.encodeToString(
                        Change(
                            entityType = EntityType.Track,
                            entityId = parsed.mine.entityId,
                            revision = step.revision,
                            track = target,
                        ),
                    ),
                    serverRevision = step.revision,
                ),
            )
            pushTrackUpsert(parsed, target, step.revision)
        }
        Step.Stale -> ResolutionResult.Stale
        is Step.Failed -> ResolutionResult.Failure(step.error)
    }

    private suspend fun pushTrackUpsert(
        parsed: ParsedConflict,
        target: TrackPayload,
        base: Long,
    ): ResolutionResult = when (
        val step = push(parsed, MutationOp.Upsert, json.encodeToJsonElement(target), base)
    ) {
        is Step.Applied -> {
            applyTrackTarget(parsed, target, step.revision)
            clearConflicts(parsed)
            ResolutionResult.Resolved
        }
        Step.Stale -> ResolutionResult.Stale
        is Step.Failed -> ResolutionResult.Failure(step.error)
    }

    private suspend fun pushTrackDelete(
        parsed: ParsedConflict,
        base: Long,
    ): ResolutionResult = when (val step = push(parsed, MutationOp.Delete, null, base)) {
        is Step.Applied -> {
            deletion.apply(
                parsed.mine.entityId,
                step.revision,
                DeletionOrigin.Local,
            )
            clearConflicts(parsed)
            ResolutionResult.Resolved
        }
        Step.Stale -> ResolutionResult.Stale
        is Step.Failed -> ResolutionResult.Failure(step.error)
    }

    private suspend fun applyServerTrack(parsed: ParsedConflict): ResolutionResult {
        val change = parsed.server
        if (change == null || change.deleted) {
            deletion.apply(
                parsed.mine.entityId,
                change?.revision ?: parsed.entity.serverRevision,
                DeletionOrigin.Remote,
            )
        } else {
            val payload = change.track
                ?: return ResolutionResult.Failure(
                    SyncError.InvalidResponse("The server change had no track fields"),
                )
            applyTrackTarget(
                parsed,
                payload.copy(youtubeId = payload.youtubeId ?: parsed.mineTrack?.youtubeId),
                change.revision,
            )
        }
        clearConflicts(parsed)
        return ResolutionResult.Resolved
    }

    private suspend fun applyTrackTarget(
        parsed: ParsedConflict,
        payload: TrackPayload,
        revision: Long,
    ) {
        val now = clock.now()
        val local = trackDao.getAnyById(parsed.mine.entityId)
        trackDao.upsert(
            local?.applyRemoteTrack(payload, revision, now)
                ?: payload.toTrackEntity(parsed.mine.entityId, revision, now),
        )
        // Restoring a locally deleted track needs its file fetched again.
        mirror.request()
    }

    private suspend fun resolvePlaylist(
        parsed: ParsedConflict,
        resolution: Resolution,
    ): ResolutionResult {
        val mine = parsed.minePlaylist
        val serverDeleted = parsed.server == null || parsed.server.deleted
        val mineDeleted = parsed.mine.op == MutationOp.Delete
        val base = parsed.entity.serverRevision

        return when {
            resolution == Resolution.KeepAllServer -> applyServerPlaylist(parsed)
            resolution == Resolution.ConfirmDeletion -> if (serverDeleted) {
                applyServerPlaylist(parsed)
            } else {
                pushPlaylistDelete(parsed, base)
            }
            mineDeleted -> when (resolution) {
                Resolution.KeepAllMine, Resolution.ConfirmDeletion ->
                    pushPlaylistDelete(parsed, base)
                else -> applyServerPlaylist(parsed)
            }
            mine == null -> {
                conflictDao.delete(parsed.entity.id)
                ResolutionResult.Missing
            }
            serverDeleted -> {
                val target = targetPlaylist(parsed, mine, resolution)
                    ?: return ResolutionResult.Missing
                restoreThenUpsertPlaylist(parsed, target, base)
            }
            else -> {
                val target = targetPlaylist(parsed, mine, resolution)
                    ?: return ResolutionResult.Missing
                pushPlaylistUpsert(parsed, target, base)
            }
        }
    }

    private fun targetPlaylist(
        parsed: ParsedConflict,
        mine: PlaylistPayload,
        resolution: Resolution,
    ): PlaylistPayload? {
        val server = parsed.serverPlaylist
        return when (resolution) {
            Resolution.KeepAllServer -> server
            Resolution.KeepAllMine, Resolution.RestoreTrack -> mine
            is Resolution.KeepOrder -> mine.copy(
                items = if (resolution.choice == FieldChoice.Server) {
                    server?.items.orEmpty()
                } else {
                    mine.items
                },
            )
            is Resolution.PerField -> {
                if (server == null) {
                    mine
                } else {
                    mine.copy(
                        name = if (resolution.choices["name"] == FieldChoice.Server) {
                            server.name
                        } else {
                            mine.name
                        },
                        description = if (
                            resolution.choices["description"] == FieldChoice.Server
                        ) {
                            server.description
                        } else {
                            mine.description
                        },
                        items = if (resolution.choices["order"] == FieldChoice.Server) {
                            server.items
                        } else {
                            mine.items
                        },
                    )
                }
            }
            Resolution.ConfirmDeletion -> null
        }
    }

    private suspend fun restoreThenUpsertPlaylist(
        parsed: ParsedConflict,
        target: PlaylistPayload,
        base: Long,
    ): ResolutionResult = when (val step = push(parsed, MutationOp.Restore, null, base)) {
        is Step.Applied -> {
            conflictDao.insert(
                parsed.entity.copy(
                    serverJson = json.encodeToString(
                        Change(
                            entityType = EntityType.Playlist,
                            entityId = parsed.mine.entityId,
                            revision = step.revision,
                            playlist = target,
                        ),
                    ),
                    serverRevision = step.revision,
                ),
            )
            pushPlaylistUpsert(parsed, target, step.revision)
        }
        Step.Stale -> ResolutionResult.Stale
        is Step.Failed -> ResolutionResult.Failure(step.error)
    }

    private suspend fun pushPlaylistUpsert(
        parsed: ParsedConflict,
        target: PlaylistPayload,
        base: Long,
    ): ResolutionResult = when (
        val step = push(parsed, MutationOp.Upsert, json.encodeToJsonElement(target), base)
    ) {
        is Step.Applied -> {
            applyPlaylistTarget(parsed, target, step.revision)
            clearConflicts(parsed)
            ResolutionResult.Resolved
        }
        Step.Stale -> ResolutionResult.Stale
        is Step.Failed -> ResolutionResult.Failure(step.error)
    }

    private suspend fun pushPlaylistDelete(
        parsed: ParsedConflict,
        base: Long,
    ): ResolutionResult = when (val step = push(parsed, MutationOp.Delete, null, base)) {
        is Step.Applied -> {
            markPlaylistDeleted(parsed, step.revision)
            clearConflicts(parsed)
            ResolutionResult.Resolved
        }
        Step.Stale -> ResolutionResult.Stale
        is Step.Failed -> ResolutionResult.Failure(step.error)
    }

    private suspend fun applyServerPlaylist(parsed: ParsedConflict): ResolutionResult {
        val change = parsed.server
        if (change == null || change.deleted) {
            markPlaylistDeleted(parsed, change?.revision ?: parsed.entity.serverRevision)
        } else {
            val payload = change.playlist
                ?: return ResolutionResult.Failure(
                    SyncError.InvalidResponse("The server change had no playlist fields"),
                )
            applyPlaylistTarget(parsed, payload, change.revision)
        }
        clearConflicts(parsed)
        return ResolutionResult.Resolved
    }

    private suspend fun applyPlaylistTarget(
        parsed: ParsedConflict,
        payload: PlaylistPayload,
        revision: Long,
    ) {
        val id = parsed.mine.entityId
        val now = clock.now()
        val local = playlistDao.getAnyById(id)
        val existing = playlistDao.getItems(id).associateBy { item -> item.id }
        val playlist = (local ?: PlaylistEntity(
            id = id,
            name = payload.name,
            description = payload.description,
            createdAt = now,
            updatedAt = now,
            baseRevision = null,
            dirty = false,
            deletedAt = null,
        )).copy(
            name = payload.name,
            description = payload.description,
            updatedAt = now,
            baseRevision = revision,
            dirty = false,
            deletedAt = null,
        )
        playlistDao.replaceWithItems(
            playlist,
            payload.toItemEntities(id, existing, now),
        )
    }

    private suspend fun markPlaylistDeleted(parsed: ParsedConflict, revision: Long) {
        val local = playlistDao.getAnyById(parsed.mine.entityId) ?: return
        val now = clock.now()
        playlistDao.upsert(
            local.copy(
                deletedAt = now,
                updatedAt = now,
                baseRevision = revision,
                dirty = false,
            ),
        )
    }

    private suspend fun push(
        parsed: ParsedConflict,
        op: MutationOp,
        payload: JsonElement?,
        baseRevision: Long,
    ): Step {
        val mutation = Mutation(
            mutationId = letheUuid5(
                "conflict:${parsed.entity.id}:${op.name}:$baseRevision:" +
                    payload?.toString().orEmpty(),
            ),
            entityType = parsed.mine.entityType,
            entityId = parsed.mine.entityId,
            op = op,
            baseRevision = baseRevision,
            payload = payload,
        )
        return when (val outcome = pusher.push(listOf(mutation))) {
            is PushOutcome.Failure -> Step.Failed(outcome.error)
            is PushOutcome.Response -> {
                val result = outcome.results.firstOrNull { it.mutationId == mutation.mutationId }
                    ?: return Step.Failed(
                        SyncError.InvalidResponse("The server did not acknowledge the resolution"),
                    )
                when (result.status) {
                    MutationStatus.Applied -> result.revision?.let { revision ->
                        Step.Applied(revision)
                    } ?: Step.Failed(
                        SyncError.InvalidResponse("The server did not return a revision"),
                    )
                    MutationStatus.Conflict -> {
                        refreshServerSide(parsed, result.current, result.revision)
                        Step.Stale
                    }
                    MutationStatus.Error -> Step.Failed(
                        SyncError.InvalidResponse(
                            result.error ?: "The server rejected the resolution",
                        ),
                    )
                }
            }
        }
    }

    private suspend fun refreshServerSide(
        parsed: ParsedConflict,
        current: Change?,
        revision: Long?,
    ) {
        conflictDao.insert(
            parsed.entity.copy(
                serverJson = current?.let { change -> json.encodeToString(change) } ?: "null",
                serverRevision = revision ?: current?.revision ?: parsed.entity.serverRevision,
            ),
        )
    }

    private suspend fun clearConflicts(parsed: ParsedConflict) {
        conflictDao.deleteForEntity(
            parsed.mine.entityType.wireName,
            parsed.mine.entityId,
        )
    }

    private sealed interface Step {
        data class Applied(val revision: Long) : Step
        data object Stale : Step
        data class Failed(val error: SyncError) : Step
    }
}
