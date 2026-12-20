package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.data.db.dao.ConflictDao
import dev.benyamin.lethe.data.db.dao.ExclusionDao
import dev.benyamin.lethe.data.db.dao.PlayEventDao
import dev.benyamin.lethe.data.db.dao.PlaylistDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.util.letheUuid5
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement

/**
 * Converts local dirty rows into idempotent push mutations. Mutation IDs are
 * derived from the entity and its local update time, so a crash between push
 * and acknowledgement reuses the same key instead of applying an edit twice.
 *
 * Rows with an unresolved conflict are skipped: the conflict inbox owns the
 * next write for that entity, and background sync must not keep rediscovering
 * the same conflict.
 */
@Singleton
class MutationBuilder @Inject constructor(
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    private val playEventDao: PlayEventDao,
    private val conflictDao: ConflictDao,
    private val exclusionDao: ExclusionDao,
    private val json: Json,
) {

    data class PendingMutation(
        val mutation: Mutation,
        /** Local updatedAt for tracks and playlists; null for play events. */
        val updatedAt: Long? = null,
    )

    suspend fun build(blockedBlobHashes: Set<String> = emptySet()): List<PendingMutation> {
        val conflicted = conflictDao.conflictedKeys().toSet()
        // Local exclusions are not server state: an excluded track upsert is
        // parked (not a blocked upload) so it does not make every sync partial.
        val excluded = exclusionDao.getAll().map { exclusion -> exclusion.trackId }.toSet()

        val tracks = trackDao.getDirty()
            .filter { track ->
                "track:${track.id}" !in conflicted &&
                    (track.deletedAt != null || track.id !in excluded) &&
                    (
                        track.deletedAt != null ||
                            track.blobHash == null ||
                            track.blobHash !in blockedBlobHashes
                        )
            }
            .sortedBy { track -> track.updatedAt }
            .map { track -> trackMutation(track) }

        val playlists = playlistDao.getDirty()
            .filter { playlist -> "playlist:${playlist.id}" !in conflicted }
            .sortedBy { playlist -> playlist.updatedAt }
            .map { playlist -> playlistMutation(playlist) }

        val events = playEventDao.unsynced()
            .sortedBy { event -> event.playedAtUtc }
            .map { event -> playEventMutation(event) }

        return tracks + playlists + events
    }

    fun trackMutation(track: TrackEntity): PendingMutation {
        val op = if (track.deletedAt != null) MutationOp.Delete else MutationOp.Upsert
        val payload = if (op == MutationOp.Upsert) {
            json.encodeToJsonElement(trackPayload(track))
        } else {
            null
        }
        return PendingMutation(
            mutation = Mutation(
                mutationId = mutationId("track", track.id, track.updatedAt, op),
                entityType = EntityType.Track,
                entityId = track.id,
                op = op,
                baseRevision = track.baseRevision ?: 0,
                payload = payload,
            ),
            updatedAt = track.updatedAt,
        )
    }

    suspend fun playlistMutation(playlist: PlaylistEntity): PendingMutation {
        val op = if (playlist.deletedAt != null) MutationOp.Delete else MutationOp.Upsert
        val payload = if (op == MutationOp.Upsert) {
            json.encodeToJsonElement(playlistPayload(playlist))
        } else {
            null
        }
        return PendingMutation(
            mutation = Mutation(
                mutationId = mutationId("playlist", playlist.id, playlist.updatedAt, op),
                entityType = EntityType.Playlist,
                entityId = playlist.id,
                op = op,
                baseRevision = playlist.baseRevision ?: 0,
                payload = payload,
            ),
            updatedAt = playlist.updatedAt,
        )
    }

    fun playEventMutation(event: PlayEventEntity): PendingMutation = PendingMutation(
        mutation = Mutation(
            mutationId = mutationId(
                "play_event",
                event.id,
                event.playedAtUtc,
                MutationOp.Upsert,
            ),
            entityType = EntityType.PlayEvent,
            entityId = event.id,
            op = MutationOp.Upsert,
            baseRevision = null,
            payload = json.encodeToJsonElement(playEventPayload(event)),
        ),
    )

    fun trackPayload(track: TrackEntity): TrackPayload = TrackPayload(
        title = track.title,
        artist = track.artist,
        album = track.album,
        albumArtist = track.albumArtist,
        year = track.year,
        trackNo = track.trackNo,
        discNo = track.discNo,
        genre = track.genre,
        composer = track.composer,
        comment = track.comment,
        durationMs = track.durationMs,
        format = track.format,
        sampleRate = track.sampleRate,
        channels = track.channels,
        bitRate = track.bitRate,
        relativePath = track.relativePath,
        fileSize = track.fileSize,
        blobHash = track.blobHash,
        artworkHash = track.artworkHash,
        favourite = track.favourite,
        youtubeId = track.youtubeId,
    )

    suspend fun playlistPayload(playlist: PlaylistEntity): PlaylistPayload = PlaylistPayload(
        name = playlist.name,
        description = playlist.description,
        items = playlistDao.getItems(playlist.id).map { item ->
            PlaylistItemPayload(
                id = item.id,
                trackId = item.trackId,
                position = item.position,
            )
        },
    )

    fun playEventPayload(event: PlayEventEntity): PlayEventPayload = PlayEventPayload(
        trackId = event.trackId,
        deviceId = event.deviceId,
        playedAt = Instant.ofEpochMilli(event.playedAtUtc).toString(),
        offsetMinutes = event.offsetMinutes,
        durationMs = event.durationMs,
        listenedMs = event.listenedMs,
        completed = event.completed,
        skipped = event.skipped,
        titleSnapshot = event.titleSnapshot,
        artistSnapshot = event.artistSnapshot,
        albumSnapshot = event.albumSnapshot,
        genreSnapshot = event.genreSnapshot,
        artworkHashSnapshot = event.artworkHashSnapshot,
    )

    private fun mutationId(
        type: String,
        entityId: String,
        updatedAt: Long,
        op: MutationOp,
    ): String = letheUuid5("mutation:$type:$entityId:$updatedAt:${op.name.lowercase()}")
}
