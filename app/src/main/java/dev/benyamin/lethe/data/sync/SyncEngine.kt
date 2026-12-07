package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.data.db.dao.ConflictDao
import dev.benyamin.lethe.data.db.dao.PlayEventDao
import dev.benyamin.lethe.data.db.dao.PlaylistDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.ConflictEntity
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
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
    data class Partial(val conflicts: Int, val error: String?) : SyncResult
    data class Failure(val error: SyncError) : SyncResult
}

/**
 * One foreground sync invocation for the setup screen. The worker and the
 * screen share the engine, so this seam also keeps UI tests independent of the
 * whole database stack.
 */
fun interface SyncRunner {
    suspend fun run(): SyncResult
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
    private val syncState: SyncStateRepository,
    private val mutations: MutationBuilder,
    private val json: Json,
    private val clock: Clock,
) {

    private val mutex = Mutex()

    suspend fun sync(): SyncResult = mutex.withLock { syncLocked() }

    private suspend fun syncLocked(): SyncResult {
        val config = configRepository.config.first() ?: return SyncResult.Success(0, 0)
        if (config.urls.isEmpty()) {
            return fail(SyncError.Offline, "No server URL is configured")
        }
        if (tokenStore.get() == null || configRepository.authRevoked.first()) {
            return tokenRevoked()
        }
        syncState.setServerId(config.id)

        var url = selector.current()
        val attempted = mutableSetOf<String>()
        while (url != null && attempted.add(url)) {
            try {
                val result = syncAgainst(apiFactory.create(url))
                selector.markSuccess(url)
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

    private suspend fun syncAgainst(api: SyncApi): SyncResult {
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

        var pushed = 0
        var conflicts = 0
        var pushError: String? = null
        for (batch in mutations.build().chunked(PUSH_BATCH_SIZE)) {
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
                        storeConflict(pending.mutation, result.current, result.revision)
                        conflicts++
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
        return if (conflicts == 0 && pushError == null) {
            SyncResult.Success(pulled, pushed)
        } else {
            SyncResult.Partial(conflicts, pushError)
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
        for (change in changes) {
            when (change.entityType) {
                EntityType.Track -> applyTrack(change)
                EntityType.Playlist -> applyPlaylist(change)
                EntityType.PlayEvent -> applyPlayEvent(change)
            }
        }
    }

    private suspend fun applyTrack(change: Change) {
        val local = trackDao.getAnyById(change.entityId)
        if (change.deleted) {
            if (local == null || local.dirty) {
                return
            }
            if ((local.baseRevision ?: UNKNOWN_REVISION) >= change.revision) {
                return
            }
            trackDao.applyRemoteDelete(local.id, clock.now(), change.revision)
            return
        }

        val payload = change.track
            ?: throw SyncException(
                SyncError.InvalidResponse("A track change had no track fields"),
            )
        val now = clock.now()
        if (local == null) {
            trackDao.upsert(payload.toEntity(change.entityId, change.revision, now))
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

        trackDao.upsert(
            local.copy(
                title = payload.title,
                artist = payload.artist,
                album = payload.album,
                albumArtist = payload.albumArtist,
                year = payload.year,
                trackNo = payload.trackNo,
                discNo = payload.discNo,
                genre = payload.genre,
                composer = payload.composer,
                comment = payload.comment,
                durationMs = payload.durationMs,
                format = payload.format,
                sampleRate = payload.sampleRate,
                channels = payload.channels,
                bitRate = payload.bitRate,
                relativePath = payload.relativePath,
                fileSize = payload.fileSize,
                blobHash = payload.blobHash,
                artworkHash = payload.artworkHash,
                updatedAt = now,
                baseRevision = change.revision,
                dirty = false,
                deletedAt = null,
            ),
        )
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
                payload.toItems(change.entityId, emptyMap(), now),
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
            payload.toItems(change.entityId, existingItems, now),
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
        configRepository.markAuthRevoked()
        syncState.setError("Reconnect this device")
        return SyncResult.Failure(SyncError.TokenRevoked)
    }

    private suspend fun fail(error: SyncError, message: String): SyncResult {
        syncState.setError(message)
        return SyncResult.Failure(error)
    }

    private fun TrackPayload.toEntity(id: String, revision: Long, now: Long): TrackEntity =
        TrackEntity(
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
            filePath = "",
            fileSize = fileSize,
            blobHash = blobHash,
            artworkHash = artworkHash,
            importedAt = now,
            addedAt = now,
            updatedAt = now,
            lastPlayedAt = null,
            baseRevision = revision,
            dirty = false,
            deletedAt = null,
        )

    private fun PlaylistPayload.toItems(
        playlistId: String,
        existing: Map<String, PlaylistItemEntity>,
        now: Long,
    ): List<PlaylistItemEntity> = items.map { item ->
        PlaylistItemEntity(
            id = item.id,
            playlistId = playlistId,
            trackId = item.trackId,
            position = item.position,
            addedAt = existing[item.id]?.addedAt ?: now,
        )
    }

    private companion object {
        const val PULL_PAGE_SIZE = 500
        const val PUSH_BATCH_SIZE = 100
        const val UNKNOWN_REVISION = -1L
    }
}
