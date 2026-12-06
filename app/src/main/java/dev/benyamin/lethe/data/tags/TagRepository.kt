package dev.benyamin.lethe.data.tags

import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.toTrack
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Applies tag edits to the local database immediately. File rewriting is a
 * separate, explicit action; this repository only owns metadata and artwork.
 */
@Singleton
class TagRepository @Inject constructor(
    private val trackDao: TrackDao,
    private val storage: LibraryStorage,
    private val clock: Clock,
) {

    suspend fun track(trackId: String): Track? = trackDao.getById(trackId)?.toTrack()

    suspend fun applyPatch(trackId: String, patch: TagPatch): Track = withContext(Dispatchers.IO) {
        val entity = trackDao.getById(trackId)
            ?: throw IllegalArgumentException("Track $trackId not found")

        val artworkHash = when (val change = patch.artwork) {
            FieldChange.Unchanged -> entity.artworkHash
            FieldChange.Clear -> null
            is FieldChange.Set -> change.value?.let { bytes -> storeArtwork(bytes) }
        }

        val updated = entity.copy(
            title = patch.title.resolveRequiredText(entity.title),
            artist = patch.artist.resolveRequiredText(entity.artist),
            album = patch.album.resolveRequiredText(entity.album),
            albumArtist = patch.albumArtist.resolveRequiredText(entity.albumArtist),
            year = patch.year.resolveNullableNumber(entity.year),
            trackNo = patch.trackNo.resolveNullableNumber(entity.trackNo),
            discNo = patch.discNo.resolveNullableNumber(entity.discNo),
            genre = patch.genre.resolveNullableText(entity.genre),
            composer = patch.composer.resolveNullableText(entity.composer),
            comment = patch.comment.resolveNullableText(entity.comment),
            artworkHash = artworkHash,
            updatedAt = clock.now(),
            dirty = true,
        )

        trackDao.upsert(updated)
        updated.toTrack()
    }

    private fun storeArtwork(bytes: ByteArray): String {
        validateArtwork(bytes).getOrThrow()
        val hash = sha256(bytes)
        val file = storage.artworkFile(hash)
        if (!file.exists()) {
            file.parentFile?.mkdirs()
            file.writeBytes(bytes)
        }
        return hash
    }
}
