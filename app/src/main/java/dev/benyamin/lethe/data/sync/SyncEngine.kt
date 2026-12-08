package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.data.db.dao.BlobTrashDao
import dev.benyamin.lethe.data.db.dao.ConflictDao
import dev.benyamin.lethe.data.db.dao.PlayEventDao
import dev.benyamin.lethe.data.db.dao.PlaylistDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.ConflictEntity
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.DeletionOrigin
import dev.benyamin.lethe.data.library.TrackDeletion
import dev.benyamin.lethe.data.settings.TransferBlock
import dev.benyamin.lethe.data.settings.TransferGate
import dev.benyamin.lethe.util.Clock
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement

sealed interface SyncResult {
    data class Success(val pulled: Int, val pushed: Int) : SyncResult
    data class Partial(
        val conflicts: Int,
        val error: String?,
        val transfersBlocked: TransferBlock? = null,
    ) : SyncResult
    data class Failure(val error: SyncError) : SyncResult
}

/** One push of hand-built mutations, used by the conflict resolver. */
sealed interface PushOutcome {
    data class Response(val results: List<MutationResult>) : PushOutcome
    data class Failure(val error: SyncError) : PushOutcome
}

fun interface MutationPusher {
    suspend fun push(mutations: List<Mutation>): PushOutcome
}

/**
 * Pulls server changes, applies them without overwriting local edits, then
 * pushes dirty rows in idempotent batches. Conflicts are recorded in the
 * inbox and never block the rest of the batch.
 */
@Singleton
class SyncEngine @Inject constructor(
    private val apiFactory: SyncApiFactory,
    private val selector: ServerUrlSelector,
    private val configRepository: ServerConfigRepository,
    private val tokenStore: TokenStore,
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    private val playEventDao: PlayEventDao,
    private val conflictDao: ConflictDao,
    private val blobTrashDao: BlobTrashDao,
    private val trackDeletion: TrackDeletion,
    private val syncState: SyncStateRepository,
    private val mutations: MutationBuilder,
    private val uploads: UploadQueue,
    private val mirror: MirrorTrigger,
    private val transferGate: TransferGate = TransferGate { null },
    private val json: Json,
    private val clock: Clock,
) {

    private val mutex = Mutex()

    suspend fun sync(progress: SyncProgressSink = SyncProgressSink.None): SyncResult =
        mutex.withLock { syncLocked(progress) }

    /**
     * Pushes a hand-built batch (conflict resolutions) through the same URL
     * failover and auth handling as a normal sync.
     */
    suspend fun push(mutations: List<Mutation>): PushOutcome = mutex.withLock {
        pushLocked(mutations)
    }

    private suspend fun pushLocked(mutations: List<Mutation>): PushOutcome {
        if (configRepository.config.first() == null) {
            return PushOutcome.Failure(SyncError.Offline)
        }
        if (tokenStore.get() == null || configRepository.authRevoked.first()) {
            markTokenRevoked()
            return PushOutcome.Failure(SyncError.TokenRevoked)
        }

        var url = selector.current()
        val attempted = mutableSetOf<String>()
        while (url != null && attempted.add(url)) {
            try {
                val response = apiFactory.create(url).push(mutations)
                selector.markSuccess(url)
                return PushOutcome.Response(response.results)
            } catch (error: SyncException) {
                when (val reason = error.error) {
                    is SyncError.Network, SyncError.Offline -> {
                        selector.markFailure(url)
                        url = selector.next(url, attempted)
                    }
                    else -> {
                        if (reason == SyncError.TokenRevoked) {
                            markTokenRevoked()
                        } else {
                            syncState.setError(reason.toString())
                        }
                        return PushOutcome.Failure(reason)
                    }
                }
            }
        }
        return PushOutcome.Failure(SyncError.Offline)
    }

    private suspend fun syncLocked(progress: SyncProgressSink): SyncResult {
        val config = configRepository.config.first() ?: return SyncResult.Success(0, 0)
        if (config.urls.isEmpty()) {
            return fail(SyncError.Offline, "No server URL is configured")
        }
        if (tokenStore.get() == null || configRepository.authRevoked.first()) {
            return tokenRevoked()
        }
        syncState.setServerId(config.id)
        progress.phase(SyncPhase.Pulling)

        var url = selector.current()
        val attempted = mutableSetOf<String>()
        while (url != null && attempted.add(url)) {
            try {
                val result = syncAgainst(apiFactory.create(url), progress)
                selector.markSuccess(url)
                if (result.shouldMirror()) {
                    mirror.request()
                }
                return result
            } catch (error: SyncException) {
                when (val reason = error.error) {
                    is SyncError.Network, SyncError.Offline -> {
                        selector.markFailure(url)
                        url = selector.next(url, attempted)
                    }
                    else -> return handleFailure(reason)
                }
            }
        }
        return fail(SyncError.Offline, "No server URL is reachable")
    }

    private fun SyncResult.shouldMirror(): Boolean = this !is SyncResult.Failure

    private suspend fun syncAgainst(
        api: SyncApi,
        progress: SyncProgressSink,
    ): SyncResult {
        var pulled = 0
        var cursor = syncState.snapshot().cursor
        while (true) {
            val page = api.pull(cursor, PULL_PAGE_SIZE)
            applyChanges(page.changes)
            pulled += page.changes.size

            val next = maxOf(page.nextCursor, cursor)
            val advanced = next > cursor
            cursor = next
            syncState.setCursor(cursor)
            if (!page.hasMore || !advanced) {
                break
            }
        }

        progress.phase(SyncPhase.Uploading)
        val transferBlock = transferGate.blockReason()
        var filesTotal = 0
        var bytesTotal = 0L
        val drained = uploads.drain(
            allowTransfers = transferBlock == null,
            onStart = { files, bytes ->
                filesTotal = files
                bytesTotal = bytes
                progress.upload(0, files, 0L, bytes)
            },
            onProgress = { filesDone, bytesDone ->
                progress.upload(filesDone, filesTotal, bytesDone, bytesTotal)
            },
        )
        progress.phase(SyncPhase.Pushing)
        var pushed = 0
        var conflicts = 0
        var pushError: String? = null
        for (batch in mutations.build(drained.blocked).chunked(PUSH_BATCH_SIZE)) {
            val response = api.push(batch.map { pending -> pending.mutation })
            val pendingById = batch.associateBy { pending -> pending.mutation.mutationId }
            val acknowledged = mutableSetOf<String>()

            for (result in response.results) {
                val pending = pendingById[result.mutationId] ?: continue
                acknowledged += result.mutationId
                when (result.status) {
                    MutationStatus.Applied -> {
                        val revision = result.revision
                        if (revision == null) {
                            pushError = "The server did not return a revision"
                        } else {
                            markApplied(pending, revision)
                            pushed++
                        }
                    }
                    MutationStatus.Conflict -> {
                        val accepted = acknowledgedRevision(pending, result)
                        if (accepted != null) {
                            markApplied(pending, accepted)
                            pushed++
                        } else {
                            storeConflict(pending.mutation, result.current, result.revision)
                            conflicts++
                        }
                    }
                    MutationStatus.Error -> {
                        pushError = result.error ?: "The server rejected a change"
                    }
                }
            }
            if (pendingById.keys.any { id -> id !in acknowledged }) {
                pushError = "The server did not acknowledge every change"
            }
        }
        syncState.setPushCompleted()
        if (conflicts == 0 && pushError == null && drained.blocked.isEmpty()) {
            clearAcknowledgedTrash()
        }
        val uploadError = if (drained.blocked.isEmpty()) {
            null
        } else {
            "Some audio files are not on the server yet"
        }
        return if (conflicts == 0 && pushError == null && uploadError == null) {
            SyncResult.Success(pulled, pushed)
        } else {
            SyncResult.Partial(
                conflicts = conflicts,
                error = pushError ?: uploadError,
                transfersBlocked = transferBlock?.takeIf { drained.blocked.isNotEmpty() },
            )
        }
    }

    /**
     * The server bumps every playlist a deleted track belonged to. When the
     * same push also carries the client's own playlist rewrite, its base
     * revision is already stale although the content is identical. Accept the
     * server revision instead of asking the user to resolve a conflict that
     * has exactly one answer.
     */
    private fun acknowledgedRevision(
        pending: MutationBuilder.PendingMutation,
        result: MutationResult,
    ): Long? {
        val mutation = pending.mutation
        if (mutation.op != MutationOp.Upsert) {
            return null
        }
        val current = result.current ?: return null
        if (current.deleted) {
            return null
        }
        val serverPayload = when (mutation.entityType) {
            EntityType.Track -> current.track?.let { track -> json.encodeToJsonElement(track) }
            EntityType.Playlist ->
                current.playlist?.let { playlist -> json.encodeToJsonElement(playlist) }
            EntityType.PlayEvent -> null
        } ?: return null
        if (serverPayload != mutation.payload) {
            return null
        }
        return result.revision ?: current.revision
    }

    /**
     * The server trashes a rewritten blob as part of accepting the track
     * upsert, so once every dirty row has been accepted the local pending
     * markers have served their purpose. A failed or conflicted push keeps
     * them so the rewrite is retried with its trash bookkeeping intact.
     */
    private suspend fun clearAcknowledgedTrash() {
        for (row in blobTrashDao.pending()) {
            if (trackDao.countLiveByBlobHash(row.hash) == 0) {
                blobTrashDao.delete(row.hash)
            }
        }
    }

    private suspend fun markApplied(
        pending: MutationBuilder.PendingMutation,
        revision: Long,
    ) {
        val mutation = pending.mutation
        when (mutation.entityType) {
            EntityType.Track -> pending.updatedAt?.let { updatedAt ->
                trackDao.markSynced(mutation.entityId, revision, updatedAt)
            }
            EntityType.Playlist -> pending.updatedAt?.let { updatedAt ->
                playlistDao.markSynced(mutation.entityId, revision, updatedAt)
            }
            EntityType.PlayEvent -> playEventDao.markSynced(listOf(mutation.entityId))
        }
    }

    private suspend fun storeConflict(
        mutation: Mutation,
        current: Change?,
        revision: Long?,
    ) {
        if (mutation.entityType == EntityType.PlayEvent) {
            return
        }
        val entityType = mutation.entityType.wireName
        val serverRevision = revision ?: current?.revision ?: UNKNOWN_REVISION
        if (conflictDao.exists(entityType, mutation.entityId, serverRevision)) {
            return
        }
        conflictDao.insert(
            ConflictEntity(
                id = UUID.randomUUID().toString(),
                entityType = entityType,
                entityId = mutation.entityId,
                field = null,
                mineJson = json.encodeToString(mutation),
                serverJson = current?.let { change -> json.encodeToString(change) } ?: "null",
                baseRevision = mutation.baseRevision,
                serverRevision = serverRevision,
                createdAt = clock.now(),
            ),
        )
    }

    private suspend fun applyChanges(changes: List<Change>) {
        val conflicted = conflictDao.conflictedKeys().toSet()
        for (change in changes) {
            when (change.entityType) {
                EntityType.Track -> {
                    if (change.deleted) {
                        applyTrackTombstone(change, conflicted)
                    } else {
                        applyTrack(change)
                    }
                }
                EntityType.Playlist -> applyPlaylist(change)
                EntityType.PlayEvent -> applyPlayEvent(change)
            }
        }
    }

    /**
     * A tombstone deletes the local file too, but an unresolved conflict owns
     * that track until the user chooses. Playlist entries are not touched here:
     * the server's own playlist revision follows in the same pull.
     */
    private suspend fun applyTrackTombstone(change: Change, conflicted: Set<String>) {
        if ("track:${change.entityId}" in conflicted) {
            return
        }
        val local = trackDao.getAnyById(change.entityId) ?: return
        if (local.deletedAt != null || local.dirty) {
            return
        }
        if ((local.baseRevision ?: UNKNOWN_REVISION) >= change.revision) {
            return
        }
        trackDeletion.apply(local.id, change.revision, DeletionOrigin.Remote)
    }

    private suspend fun applyTrack(change: Change) {
        val local = trackDao.getAnyById(change.entityId)
        val payload = change.track
            ?: throw SyncException(
                SyncError.InvalidResponse("A track change had no track fields"),
            )
        val now = clock.now()
        if (local == null) {
            trackDao.upsert(payload.toTrackEntity(change.entityId, change.revision, now))
            return
        }
        if ((local.baseRevision ?: UNKNOWN_REVISION) >= change.revision) {
            return
        }
        if (local.dirty) {
            if (json.encodeToJsonElement(mutations.trackPayload(local)) ==
                json.encodeToJsonElement(payload)
            ) {
                trackDao.markSynced(local.id, change.revision, local.updatedAt)
            }
            return
        }

        trackDao.upsert(local.applyRemoteTrack(payload, change.revision, now))
    }

    private suspend fun applyPlaylist(change: Change) {
        val local = playlistDao.getAnyById(change.entityId)
        if (change.deleted) {
            if (local == null || local.dirty) {
                return
            }
            if ((local.baseRevision ?: UNKNOWN_REVISION) >= change.revision) {
                return
            }
            playlistDao.applyRemoteDelete(local.id, clock.now(), change.revision)
            return
        }

        val payload = change.playlist
            ?: throw SyncException(
                SyncError.InvalidResponse("A playlist change had no playlist fields"),
            )
        val now = clock.now()
        if (local == null) {
            playlistDao.replaceWithItems(
                PlaylistEntity(
                    id = change.entityId,
                    name = payload.name,
                    description = payload.description,
                    createdAt = now,
                    updatedAt = now,
                    baseRevision = change.revision,
                    dirty = false,
                    deletedAt = null,
                ),
                payload.toItemEntities(change.entityId, emptyMap(), now),
            )
            return
        }
        if ((local.baseRevision ?: UNKNOWN_REVISION) >= change.revision) {
            return
        }
        if (local.dirty) {
            if (json.encodeToJsonElement(mutations.playlistPayload(local)) ==
                json.encodeToJsonElement(payload)
            ) {
                playlistDao.markSynced(local.id, change.revision, local.updatedAt)
            }
            return
        }

        val existingItems = playlistDao.getItems(local.id).associateBy { item -> item.id }
        playlistDao.replaceWithItems(
            local.copy(
                name = payload.name,
                description = payload.description,
                updatedAt = now,
                baseRevision = change.revision,
                dirty = false,
                deletedAt = null,
            ),
            payload.toItemEntities(change.entityId, existingItems, now),
        )
    }

    private suspend fun applyPlayEvent(change: Change) {
        val payload = change.playEvent
            ?: throw SyncException(
                SyncError.InvalidResponse("A play event change had no event fields"),
            )
        val playedAt = try {
            Instant.parse(payload.playedAt).toEpochMilli()
        } catch (error: DateTimeParseException) {
            throw SyncException(
                SyncError.InvalidResponse("A play event had an invalid timestamp"),
            )
        }

        playEventDao.insert(
            PlayEventEntity(
                id = change.entityId,
                trackId = payload.trackId,
                deviceId = payload.deviceId,
                playedAtUtc = playedAt,
                offsetMinutes = payload.offsetMinutes,
                durationMs = payload.durationMs,
                listenedMs = payload.listenedMs,
                completed = payload.completed,
                skipped = payload.skipped,
                titleSnapshot = payload.titleSnapshot,
                artistSnapshot = payload.artistSnapshot,
                albumSnapshot = payload.albumSnapshot,
                genreSnapshot = payload.genreSnapshot,
                artworkHashSnapshot = payload.artworkHashSnapshot,
                createdAt = playedAt,
                synced = true,
            ),
        )
    }

    private suspend fun handleFailure(error: SyncError): SyncResult =
        if (error == SyncError.TokenRevoked) {
            tokenRevoked()
        } else {
            fail(error, error.toString())
        }

    private suspend fun tokenRevoked(): SyncResult {
        markTokenRevoked()
        return SyncResult.Failure(SyncError.TokenRevoked)
    }

    private suspend fun markTokenRevoked() {
        configRepository.markAuthRevoked()
        syncState.setError("Reconnect this device")
    }

    private suspend fun fail(error: SyncError, message: String): SyncResult {
        syncState.setError(message)
        return SyncResult.Failure(error)
    }

    private companion object {
        const val PULL_PAGE_SIZE = 500
        const val PUSH_BATCH_SIZE = 100
        const val UNKNOWN_REVISION = -1L
    }
}
