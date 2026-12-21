package dev.benyamin.lethe.data.tags

import dev.benyamin.lethe.data.artwork.ArtworkRepository
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.library.toTrack
import dev.benyamin.lethe.util.Clock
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
    private val artworkRepository: ArtworkRepository,
    private val clock: Clock,
) {

    suspend fun track(trackId: String): Track? = trackDao.getById(trackId)?.toTrack()

    /** Current values shared by every selected track, for prefilling the bulk editor. */
    suspend fun sharedBulkValues(trackIds: Collection<String>): Map<BulkField, String> =
        withContext(Dispatchers.IO) {
            if (trackIds.isEmpty()) {
                return@withContext emptyMap()
            }
            val shared = trackDao.getSharedBulkFields(trackIds.toList())
            buildMap {
                shared.title?.let { put(BulkField.Title, it) }
                shared.artist?.let { put(BulkField.Artist, it) }
                shared.album?.let { put(BulkField.Album, it) }
                shared.albumArtist?.let { put(BulkField.AlbumArtist, it) }
                shared.genre?.let { put(BulkField.Genre, it) }
                shared.year?.let { put(BulkField.Year, it.toString()) }
            }
        }

    suspend fun applyPatch(trackId: String, patch: TagPatch): Track = withContext(Dispatchers.IO) {
        val entity = trackDao.getById(trackId)
            ?: throw IllegalArgumentException("Track $trackId not found")

        val updated = entity.withPatch(
            patch = patch,
            artworkHash = resolveArtwork(patch, entity.artworkHash),
            updatedAt = clock.now(),
        )

        trackDao.upsert(updated)
        updated.toTrack()
    }

    /** Applies the same sparse patch to every selected track; missing rows are ignored. */
    suspend fun applyBulk(trackIds: Collection<String>, patch: TagPatch): Int =
        withContext(Dispatchers.IO) {
            if (trackIds.isEmpty()) {
                return@withContext 0
            }
            val entities = trackDao.getByIds(trackIds.toList())
            if (entities.isEmpty()) {
                return@withContext 0
            }
            val updatedAt = clock.now()
            val updated = entities.map { entity ->
                entity.withPatch(
                    patch = patch,
                    artworkHash = resolveArtwork(patch, entity.artworkHash),
                    updatedAt = updatedAt,
                )
            }
            trackDao.upsertAll(updated)
            updated.size
        }

    private suspend fun resolveArtwork(patch: TagPatch, current: String?): String? =
        when (val change = patch.artwork) {
            FieldChange.Unchanged -> current
            FieldChange.Clear -> null
            is FieldChange.Set -> change.value?.let { bytes -> artworkRepository.import(bytes) }
        }

    private fun TrackEntity.withPatch(
        patch: TagPatch,
        artworkHash: String?,
        updatedAt: Long,
    ): TrackEntity = copy(
        title = patch.title.resolveRequiredText(title),
        artist = patch.artist.resolveRequiredText(artist),
        album = patch.album.resolveRequiredText(album),
        albumArtist = patch.albumArtist.resolveRequiredText(albumArtist),
        year = patch.year.resolveNullableNumber(year),
        trackNo = patch.trackNo.resolveNullableNumber(trackNo),
        discNo = patch.discNo.resolveNullableNumber(discNo),
        genre = patch.genre.resolveNullableText(genre),
        composer = patch.composer.resolveNullableText(composer),
        comment = patch.comment.resolveNullableText(comment),
        artworkHash = artworkHash,
        updatedAt = updatedAt,
        dirty = true,
    )
}
