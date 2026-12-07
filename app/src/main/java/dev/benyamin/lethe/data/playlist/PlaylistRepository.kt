package dev.benyamin.lethe.data.playlist

import dev.benyamin.lethe.data.db.dao.PlaylistDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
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

    /**
     * Appends [trackIds] in selection order.
     *
     * Without [allowDuplicates], a request containing a track that is already
     * in the playlist inserts nothing and reports those track IDs so the UI can
     * warn before the user commits to a second copy. A request that repeats a
     * track inserts it once unless [keepRepeats] is set; the queue uses that to
     * turn a repeated play into a repeated playlist entry.
     */
    suspend fun addTracks(
        playlistId: String,
        trackIds: List<String>,
        allowDuplicates: Boolean = false,
        keepRepeats: Boolean = false,
    ): AddResult {
        val playlist = playlistDao.getById(playlistId) ?: return AddResult(0, emptyList())
        val requested = if (keepRepeats) trackIds else trackIds.distinct()
        if (requested.isEmpty()) {
            return AddResult(0, emptyList())
        }

        val existing = playlistDao.getItems(playlistId)
        val existingIds = existing.map { item -> item.trackId }.toSet()
        val duplicates = requested.distinct().filter { trackId -> trackId in existingIds }
        if (duplicates.isNotEmpty() && !allowDuplicates) {
            return AddResult(0, duplicates)
        }

        val now = clock.now()
        var position = existing.maxOfOrNull { item -> item.position } ?: 0.0
        val items = requested.map { trackId ->
            position += POSITION_STEP
            PlaylistItemEntity(
                id = UUID.randomUUID().toString(),
                playlistId = playlistId,
                trackId = trackId,
                position = position,
                addedAt = now,
            )
        }
        playlistDao.upsertItems(items)
        touch(playlist, now)
        return AddResult(items.size, duplicates)
    }

    suspend fun removeItem(playlistId: String, itemId: String) {
        val playlist = playlistDao.getById(playlistId) ?: return
        val items = playlistDao.getItems(playlistId)
        if (items.none { item -> item.id == itemId }) {
            return
        }
        playlistDao.deleteItem(itemId)
        touch(playlist, clock.now())
    }

    /** Moves one item to an explicit fractional position. */
    suspend fun reorder(playlistId: String, itemId: String, newPosition: Double) {
        val playlist = playlistDao.getById(playlistId) ?: return
        val item = playlistDao.getItems(playlistId)
            .firstOrNull { candidate -> candidate.id == itemId }
            ?: return
        if (item.position == newPosition) {
            return
        }
        playlistDao.updateItemPosition(itemId, newPosition)
        touch(playlist, clock.now())
    }

    /**
     * Moves the item at [fromIndex] so it ends up at [toIndex] in the visible
     * order. The new position sits between its new neighbours; when that gap
     * collapses the whole list is renumbered in steps of one.
     */
    suspend fun reorderToIndex(playlistId: String, fromIndex: Int, toIndex: Int) {
        val playlist = playlistDao.getById(playlistId) ?: return
        val items = playlistDao.getItems(playlistId)
        if (fromIndex !in items.indices) {
            return
        }
        val target = toIndex.coerceIn(0, items.lastIndex)
        if (target == fromIndex) {
            return
        }

        val moved = items[fromIndex]
        val remaining = items.toMutableList().apply { removeAt(fromIndex) }
        val insertAt = target.coerceIn(0, remaining.size)
        val previous = remaining.getOrNull(insertAt - 1)
        val next = remaining.getOrNull(insertAt)

        var position = when {
            previous == null && next == null -> POSITION_STEP
            previous == null -> checkNotNull(next).position - POSITION_STEP
            next == null -> previous.position + POSITION_STEP
            else -> (previous.position + next.position) / 2.0
        }

        if (previous != null && next != null && next.position - previous.position < MIN_POSITION_GAP) {
            val rebalanced = remaining.mapIndexed { index, item ->
                item.copy(position = (index + 1) * POSITION_STEP)
            }
            playlistDao.upsertItems(rebalanced)
            position = (rebalanced[insertAt - 1].position + rebalanced[insertAt].position) / 2.0
        }

        playlistDao.updateItemPosition(moved.id, position)
        touch(playlist, clock.now())
    }

    private suspend fun touch(playlist: PlaylistEntity, now: Long) {
        playlistDao.upsert(
            playlist.copy(
                updatedAt = now,
                baseRevision = playlist.baseRevision ?: 0,
                dirty = true,
            ),
        )
    }
}

/** The first four distinct album covers, in playlist order. */
internal fun coverHashes(tracks: List<Track>): List<String> = tracks
    .mapNotNull { track -> track.artworkHash }
    .distinct()
    .take(MAX_COVERS)

private const val MAX_COVERS = 4
private const val POSITION_STEP = 1.0
private const val MIN_POSITION_GAP = 1e-6
