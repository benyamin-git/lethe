package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.db.dao.ExclusionDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.ExclusionEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.sync.MirrorTrigger
import dev.benyamin.lethe.util.Clock
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** One device-local exclusion joined with the live track it hides. */
data class ExclusionUi(
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String,
    val artworkHash: String?,
    val createdAt: Long,
)

/**
 * Device-local "remove from this device" state. An excluded track keeps its
 * server row and appears in the library with an "On server" badge, but its
 * audio file is deleted and the mirror skips it until it is restored.
 *
 * Exclusions are never turned into sync mutations: they describe what this
 * device stores, not what the library contains, so they are also absent from
 * app-data exports.
 */
@Singleton
class ExclusionRepository @Inject constructor(
    private val trackDao: TrackDao,
    private val exclusionDao: ExclusionDao,
    private val storage: LibraryStorage,
    private val mirror: MirrorTrigger,
    private val clock: Clock,
) {

    fun observeAll(): Flow<List<ExclusionUi>> =
        combine(exclusionDao.observeAll(), trackDao.observeAll()) { exclusions, tracks ->
            val live = tracks.associateBy { track -> track.id }
            exclusions.mapNotNull { exclusion ->
                val track = live[exclusion.trackId] ?: return@mapNotNull null
                ExclusionUi(
                    trackId = track.id,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    artworkHash = track.artworkHash,
                    createdAt = exclusion.createdAt,
                )
            }
        }

    suspend fun excludeTrack(trackId: String) = withContext(Dispatchers.IO) {
        val track = trackDao.getById(trackId) ?: return@withContext
        if (exclude(track, clock.now())) {
            mirror.request()
        }
    }

    suspend fun excludeAlbum(albumKey: String) = withContext(Dispatchers.IO) {
        val tracks = trackDao.observeAlbumTracks(albumKey).first()
        val now = clock.now()
        val changed = tracks.map { record -> exclude(record.track, now) }.any { it }
        if (changed) {
            mirror.request()
        }
    }

    /** Removes the exclusion and asks the mirror to fetch the audio again. */
    suspend fun restoreTrack(trackId: String) {
        exclusionDao.delete(trackId)
        mirror.request()
    }

    suspend fun restoreAll() {
        exclusionDao.deleteAll()
        mirror.request()
    }

    private suspend fun exclude(track: TrackEntity, now: Long): Boolean {
        // An unsynced track or an unuploaded rewrite only has local bytes.
        if ((track.baseRevision ?: 0) <= 0 || track.dirty) {
            return false
        }
        // Insert first so a mirror that runs concurrently already skips it.
        exclusionDao.insert(ExclusionEntity(trackId = track.id, createdAt = now))
        deleteLocalFiles(track)
        if (track.filePath.isNotBlank()) {
            trackDao.upsert(track.copy(filePath = ""))
        }
        return true
    }

    private fun deleteLocalFiles(track: TrackEntity) {
        val modernRoot = runCatching { storage.musicDir.canonicalFile }.getOrNull() ?: return
        val paths = buildList {
            if (track.filePath.isNotBlank()) {
                add(track.filePath)
            }
            if (track.relativePath.isNotBlank()) {
                add(storage.fileFor(track.relativePath).absolutePath)
            }
        }
        for (path in paths.distinct()) {
            val file = runCatching { File(path).canonicalFile }.getOrNull() ?: continue
            if (file.path == modernRoot.path || !file.path.startsWith(modernRoot.path + File.separator)) {
                continue
            }
            if (file.isFile) {
                file.delete()
            }
            File(file.path + ".part").takeIf { part -> part.isFile }?.delete()
        }
    }
}
