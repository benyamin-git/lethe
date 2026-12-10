package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.data.db.dao.ConflictDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.ConflictEntity
import dev.benyamin.lethe.util.FileSize
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Turns stored conflict rows into the field-level model the inbox renders.
 * Values are display-ready: hashes are shortened, sizes are human readable and
 * blank optional metadata is treated as absent.
 */
@Singleton
class ConflictRepository @Inject constructor(
    private val conflictDao: ConflictDao,
    private val trackDao: TrackDao,
) {

    fun observeCount(): Flow<Int> = conflictDao.observeCount()

    fun observeAll(): Flow<List<ConflictUi>> = conflictDao.observeAll()
        .map { rows -> rows.mapNotNull { row -> row.toUi() } }

    fun observe(id: String): Flow<ConflictUi?> = conflictDao.observeById(id)
        .map { row -> row?.toUi() }

    suspend fun get(id: String): ConflictUi? = conflictDao.get(id)?.toUi()

    private suspend fun ConflictEntity.toUi(): ConflictUi? {
        val parsed = parse() ?: return null
        return when (parsed.mine.entityType) {
            EntityType.Track -> trackUi(parsed)
            EntityType.Playlist -> playlistUi(parsed)
            EntityType.PlayEvent -> null
        }
    }

    private fun trackUi(parsed: ParsedConflict): ConflictUi {
        val mine = parsed.mineTrack
        val server = parsed.serverTrack
        val mineDeleted = parsed.mine.op == MutationOp.Delete
        val serverDeleted = parsed.server == null || parsed.server.deleted
        return ConflictUi(
            id = parsed.entity.id,
            type = ConflictType.Track,
            title = mine?.title ?: server?.title.orEmpty(),
            fields = if (mine != null && server != null) trackFields(mine, server) else emptyList(),
            playlistOrder = null,
            mineDeleted = mineDeleted,
            serverDeleted = serverDeleted,
            createdAt = parsed.entity.createdAt,
        )
    }

    private suspend fun playlistUi(parsed: ParsedConflict): ConflictUi {
        val mine = parsed.minePlaylist
        val server = parsed.serverPlaylist
        val mineDeleted = parsed.mine.op == MutationOp.Delete
        val serverDeleted = parsed.server == null || parsed.server.deleted
        val order = if (mine != null && server != null) playlistOrder(mine, server) else null
        return ConflictUi(
            id = parsed.entity.id,
            type = ConflictType.Playlist,
            title = mine?.name ?: server?.name.orEmpty(),
            fields = if (mine != null && server != null) playlistFields(mine, server) else emptyList(),
            playlistOrder = order,
            mineDeleted = mineDeleted,
            serverDeleted = serverDeleted,
            createdAt = parsed.entity.createdAt,
        )
    }

    private fun trackFields(mine: TrackPayload, server: TrackPayload): List<FieldConflictUi> {
        val fields = mutableListOf<FieldConflictUi>()
        fun add(field: String, mineValue: String?, serverValue: String?) {
            val left = mineValue.normalized()
            val right = serverValue.normalized()
            if (left != right) {
                fields += FieldConflictUi(field, left, right)
            }
        }

        add("title", mine.title, server.title)
        add("artist", mine.artist, server.artist)
        add("album", mine.album, server.album)
        add("albumArtist", mine.albumArtist, server.albumArtist)
        add("year", mine.year?.toString(), server.year?.toString())
        add("trackNo", mine.trackNo?.toString(), server.trackNo?.toString())
        add("discNo", mine.discNo?.toString(), server.discNo?.toString())
        add("genre", mine.genre, server.genre)
        add("composer", mine.composer, server.composer)
        add("comment", mine.comment, server.comment)
        add("artworkHash", mine.artworkHash?.take(HASH_PREFIX), server.artworkHash?.take(HASH_PREFIX))
        add("favourite", mine.favourite.toString(), server.favourite.toString())
        if (mine.blobHash != server.blobHash) {
            fields += FieldConflictUi("blobHash", audioLabel(mine), audioLabel(server))
        }
        return fields
    }

    private fun playlistFields(
        mine: PlaylistPayload,
        server: PlaylistPayload,
    ): List<FieldConflictUi> = buildList {
        val left = mine.description.normalized()
        val right = server.description.normalized()
        if (mine.name != server.name) {
            add(FieldConflictUi("name", mine.name, server.name))
        }
        if (left != right) {
            add(FieldConflictUi("description", left, right))
        }
    }

    private suspend fun playlistOrder(
        mine: PlaylistPayload,
        server: PlaylistPayload,
    ): PlaylistOrderConflict? {
        val mineIds = mine.items.sortedBy { item -> item.position }.map { item -> item.trackId }
        val serverIds = server.items.sortedBy { item -> item.position }.map { item -> item.trackId }
        if (mineIds == serverIds) {
            return null
        }
        val titles = trackDao.getByIds((mineIds + serverIds).distinct())
            .associate { track -> track.id to track.title }
        return PlaylistOrderConflict(
            mine = mineIds.map { id -> titles[id].orEmpty() },
            server = serverIds.map { id -> titles[id].orEmpty() },
        )
    }

    private fun audioLabel(payload: TrackPayload): String? {
        val hash = payload.blobHash ?: return null
        return "${hash.take(HASH_PREFIX)} · ${FileSize.format(payload.fileSize)}"
    }

    private fun String?.normalized(): String? =
        this?.takeIf { value -> value.isNotBlank() }

    private companion object {
        const val HASH_PREFIX = 8
    }
}
