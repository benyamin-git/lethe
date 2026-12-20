package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.db.dao.BlobTrashDao
import dev.benyamin.lethe.data.db.dao.DownloadDao
import dev.benyamin.lethe.data.db.dao.EmptyDownloadDao
import dev.benyamin.lethe.data.db.dao.PlayEventDao
import dev.benyamin.lethe.data.db.dao.PlaylistDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.BlobTrashEntity
import dev.benyamin.lethe.data.db.entity.BlobTrashReason
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.sync.EntityType
import dev.benyamin.lethe.data.sync.MergePayload
import dev.benyamin.lethe.data.sync.Mutation
import dev.benyamin.lethe.data.sync.MutationOp
import dev.benyamin.lethe.data.sync.MutationPusher
import dev.benyamin.lethe.data.sync.MutationStatus
import dev.benyamin.lethe.data.sync.PushOutcome
import dev.benyamin.lethe.data.sync.SyncError
import dev.benyamin.lethe.data.sync.TrackPayload
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.letheUuid5
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement

/**
 * Folds one duplicate track into another. The resolved survivor fields and the
 * chosen audio are sent as one `merge` mutation; only after the server accepts
 * them are playlist items, play history, the local rows and the blob trash
 * rewritten, so a stale or failed push leaves both tracks untouched.
 */
@Singleton
class MergeManager @Inject constructor(
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    private val playEventDao: PlayEventDao,
    private val blobTrashDao: BlobTrashDao,
    private val pusher: MutationPusher,
    private val json: Json,
    private val clock: Clock,
    private val downloadDao: DownloadDao = EmptyDownloadDao,
) {

    suspend fun merge(choice: MergeChoice): MergeResult {
        if (choice.survivorId == choice.loserId) {
            return MergeResult.Missing
        }
        val survivor = trackDao.getAnyById(choice.survivorId)
            ?.takeIf { track -> track.deletedAt == null }
            ?: return MergeResult.Missing
        val loser = trackDao.getAnyById(choice.loserId)
            ?.takeIf { track -> track.deletedAt == null }
            ?: return MergeResult.Missing

        val survivorRevision = survivor.baseRevision?.takeIf { revision -> revision > 0 }
            ?: return MergeResult.NotSynced
        val loserRevision = loser.baseRevision?.takeIf { revision -> revision > 0 }
            ?: return MergeResult.NotSynced

        val now = clock.now()
        val resolved = resolve(survivor, loser, choice, now)
        val mutation = Mutation(
            mutationId = letheUuid5(
                "merge:${survivor.id}:${loser.id}:$survivorRevision:$loserRevision:" +
                    resolved.blobHash,
            ),
            entityType = EntityType.Track,
            entityId = survivor.id,
            op = MutationOp.Merge,
            baseRevision = survivorRevision,
            payload = json.encodeToJsonElement(
                MergePayload(
                    loserId = loser.id,
                    loserRevision = loserRevision,
                    track = resolved.toPayload(),
                ),
            ),
        )

        return when (val outcome = pusher.push(listOf(mutation))) {
            is PushOutcome.Failure -> MergeResult.Failure(outcome.error)
            is PushOutcome.Response -> {
                val result = outcome.results.firstOrNull { item ->
                    item.mutationId == mutation.mutationId
                } ?: return MergeResult.Failure(
                    SyncError.InvalidResponse("The server did not acknowledge the merge"),
                )
                when (result.status) {
                    MutationStatus.Conflict -> MergeResult.Conflict
                    MutationStatus.Error -> MergeResult.Failure(
                        SyncError.InvalidResponse(
                            result.error ?: "The server rejected the merge",
                        ),
                    )
                    MutationStatus.Applied -> {
                        val revision = result.revision
                            ?: return MergeResult.Failure(
                                SyncError.InvalidResponse(
                                    "The server did not return a revision",
                                ),
                            )
                        applyMerged(survivor, loser, resolved, revision)
                        MergeResult.Success(survivor.id, revision)
                    }
                }
            }
        }
    }

    private fun resolve(
        survivor: TrackEntity,
        loser: TrackEntity,
        choice: MergeChoice,
        now: Long,
    ): TrackEntity {
        val metadata = when (choice.keepMetadataFrom) {
            MergeSide.Survivor -> survivor
            MergeSide.Loser -> loser
        }
        val audio = when (choice.keepBlobFrom) {
            MergeSide.Survivor -> survivor
            MergeSide.Loser -> loser
        }
        return survivor.copy(
            youtubeId = survivor.youtubeId ?: loser.youtubeId,
            title = metadata.title,
            artist = metadata.artist,
            album = metadata.album,
            albumArtist = metadata.albumArtist,
            year = metadata.year,
            trackNo = metadata.trackNo,
            discNo = metadata.discNo,
            genre = metadata.genre,
            composer = metadata.composer,
            comment = metadata.comment,
            artworkHash = metadata.artworkHash,
            durationMs = audio.durationMs,
            format = audio.format,
            sampleRate = audio.sampleRate,
            channels = audio.channels,
            bitRate = audio.bitRate,
            relativePath = audio.relativePath,
            filePath = audio.filePath,
            fileSize = audio.fileSize,
            blobHash = audio.blobHash,
            downloadHash = null,
            updatedAt = now,
            dirty = true,
        )
    }

    private suspend fun applyMerged(
        survivor: TrackEntity,
        loser: TrackEntity,
        resolved: TrackEntity,
        revision: Long,
    ) {
        val now = clock.now()
        trackDao.upsert(
            resolved.copy(
                baseRevision = revision,
                dirty = false,
                updatedAt = now,
            ),
        )
        trackDao.upsert(
            loser.copy(
                deletedAt = now,
                updatedAt = now,
                dirty = false,
            ),
        )
        playlistDao.reassignTrack(loser.id, survivor.id)
        playEventDao.reassignTrack(loser.id, survivor.id)
        downloadDao.deleteByTrackIds(listOf(loser.id))

        val losingBlobs = listOfNotNull(survivor.blobHash, loser.blobHash)
            .filter { hash -> hash != resolved.blobHash }
            .distinct()
        for (hash in losingBlobs) {
            if (trackDao.countLiveByBlobHash(hash) == 0) {
                blobTrashDao.insert(
                    BlobTrashEntity(
                        hash = hash,
                        reason = BlobTrashReason.Delete,
                        createdAt = now,
                        published = false,
                    ),
                )
            }
        }
    }

    private fun TrackEntity.toPayload(): TrackPayload = TrackPayload(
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
        fileSize = fileSize,
        blobHash = blobHash,
        artworkHash = artworkHash,
        favourite = favourite,
        youtubeId = youtubeId,
    )
}
