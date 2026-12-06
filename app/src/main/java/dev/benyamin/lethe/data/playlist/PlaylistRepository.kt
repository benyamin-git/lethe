package dev.benyamin.lethe.data.playlist

import dev.benyamin.lethe.data.db.dao.PlaylistDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.library.PlaylistSummary
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.toSummary
import dev.benyamin.lethe.data.library.toTrack
import dev.benyamin.lethe.util.Clock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest

@Singleton
class PlaylistRepository @Inject constructor(
    private val playlistDao: PlaylistDao,
    private val trackDao: TrackDao,
    private val clock: Clock,
) {

    fun observeAll(): Flow<List<PlaylistSummary>> = playlistDao.observeSummaries()
        .map { rows -> rows.map { row -> row.toSummary() } }

    fun observe(id: String): Flow<PlaylistDetail?> = combine(
        playlistDao.observeById(id),
        playlistDao.observeItems(id),
    ) { playlist, items -> playlist to items }
        .mapLatest { (playlist, items) ->
            if (playlist == null) {
                return@mapLatest null
            }
            val tracks = if (items.isEmpty()) {
                emptyMap()
            } else {
                trackDao.getByIds(items.map { item -> item.trackId }.distinct())
                    .associateBy { track -> track.id }
            }
            val mapped = items.mapNotNull { item ->
                tracks[item.trackId]?.let { entity ->
                    PlaylistItemUi(
                        itemId = item.id,
                        track = entity.toTrack(),
                        position = item.position,
                    )
                }
            }
            PlaylistDetail(
                summary = PlaylistSummary(
                    id = playlist.id,
                    name = playlist.name,
                    description = playlist.description,
                    trackCount = mapped.size,
                    totalDurationMs = mapped.sumOf { item -> item.track.durationMs },
                    coverHashes = coverHashes(mapped.map { item -> item.track }),
                    updatedAt = playlist.updatedAt,
                ),
                items = mapped,
            )
        }

    suspend fun create(name: String, description: String): String {
        require(name.isNotBlank()) { "Playlist name cannot be blank" }
        val now = clock.now()
        val id = UUID.randomUUID().toString()
        playlistDao.upsert(
            PlaylistEntity(
                id = id,
                name = name.trim(),
                description = description.trim().ifBlank { null },
                createdAt = now,
                updatedAt = now,
                baseRevision = 0,
                dirty = true,
                deletedAt = null,
            ),
        )
        return id
    }

    suspend fun update(id: String, name: String, description: String) {
        require(name.isNotBlank()) { "Playlist name cannot be blank" }
        val existing = playlistDao.getById(id) ?: return
        playlistDao.upsert(
            existing.copy(
                name = name.trim(),
                description = description.trim().ifBlank { null },
                updatedAt = clock.now(),
                baseRevision = existing.baseRevision ?: 0,
                dirty = true,
            ),
        )
    }

    suspend fun delete(id: String) {
        playlistDao.getById(id) ?: return
        playlistDao.markDeleted(id, clock.now())
    }
}

/** The first four distinct album covers, in playlist order. */
internal fun coverHashes(tracks: List<Track>): List<String> = tracks
    .mapNotNull { track -> track.artworkHash }
    .distinct()
    .take(MAX_COVERS)

private const val MAX_COVERS = 4
