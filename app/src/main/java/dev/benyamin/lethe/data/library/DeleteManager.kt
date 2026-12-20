package dev.benyamin.lethe.data.library

import dev.benyamin.lethe.data.db.dao.BlobTrashDao
import dev.benyamin.lethe.data.db.dao.DownloadDao
import dev.benyamin.lethe.data.db.dao.EmptyDownloadDao
import dev.benyamin.lethe.data.db.dao.PlaylistDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.entity.BlobTrashEntity
import dev.benyamin.lethe.data.db.entity.BlobTrashReason
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.sync.EntityType
import dev.benyamin.lethe.data.sync.MirrorTrigger
import dev.benyamin.lethe.data.sync.Mutation
import dev.benyamin.lethe.data.sync.MutationOp
import dev.benyamin.lethe.data.sync.MutationPusher
import dev.benyamin.lethe.data.sync.MutationStatus
import dev.benyamin.lethe.data.sync.PushOutcome
import dev.benyamin.lethe.data.sync.SyncError
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.letheUuid5
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Whether the deletion started here or arrived as a server tombstone. */
enum class DeletionOrigin {
    Local,
    Remote,
}

/**
 * Applies the local half of a delete: tombstone, playlist cleanup, file
 * removal and blob trash. A local delete stays dirty so the next sync pushes
 * the tombstone; a remote or conflict deletion records the server revision.
 */
@Singleton
class TrackDeletion @Inject constructor(
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    private val blobTrashDao: BlobTrashDao,
    private val storage: LibraryStorage,
    private val folderIndexer: FolderIndexer,
    private val clock: Clock,
    private val downloadDao: DownloadDao = EmptyDownloadDao,
) {

    suspend fun apply(
        trackId: String,
        revision: Long?,
        origin: DeletionOrigin,
    ): Boolean {
        val track = trackDao.getAnyById(trackId) ?: return false
        if (track.deletedAt != null) {
            // A conflict resolution can confirm a delete that was already
            // tombstoned locally. Adopt the server revision so the next sync
            // does not push the same delete again.
            if (revision != null && (track.baseRevision != revision || track.dirty)) {
                trackDao.upsert(
                    track.copy(
                        baseRevision = revision,
                        dirty = false,
                        updatedAt = clock.now(),
                    ),
                )
            }
            return false
        }
        val now = clock.now()
        if (origin == DeletionOrigin.Local) {
            playlistDao.removeTrackFromPlaylists(track.id, now)
        }
        trackDao.deleteQueueItems(listOf(track.id))
        trackDao.clearDeletedPlayerItem(listOf(track.id))
        trackDao.deleteExclusions(listOf(track.id))
        trackDao.upsert(
            track.copy(
                deletedAt = now,
                updatedAt = now,
                baseRevision = revision ?: track.baseRevision,
                dirty = revision == null,
                downloadHash = null,
            ),
        )
        downloadDao.deleteByTrackIds(listOf(track.id))
        deleteLocalAudio(storage, track)
        if (origin == DeletionOrigin.Local) {
            trashIfUnreferenced(track.blobHash, now)
        }
        folderIndexer.rebuild()
        return true
    }

    /** Drops a local-only row without leaving a tombstone the server never saw. */
    suspend fun forget(trackId: String): Boolean {
        val track = trackDao.getAnyById(trackId) ?: return false
        trackDao.deleteTracks(listOf(track.id))
        downloadDao.deleteByTrackIds(listOf(track.id))
        deleteLocalAudio(storage, track)
        folderIndexer.rebuild()
        return true
    }

    private suspend fun trashIfUnreferenced(hash: String?, now: Long) {
        if (hash == null || trackDao.countLiveByBlobHash(hash) > 0) {
            return
        }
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

/** Removes the audio file and any resumable part, never outside the library. */
internal fun deleteLocalAudio(storage: LibraryStorage, track: TrackEntity) {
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

/**
 * "This device" removes the file and adds an exclusion; "Everywhere" writes a
 * tombstone that the next sync pushes, removes playlist entries and queued
 * copies, and keeps the blob in trash for the server's window.
 */
@Singleton
class DeleteManager @Inject constructor(
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    private val exclusions: ExclusionRepository,
    private val deletion: TrackDeletion,
    private val pusher: MutationPusher,
    private val mirror: MirrorTrigger,
    private val clock: Clock,
) {

    suspend fun preview(trackIds: List<String>): DeletePreview = withContext(Dispatchers.IO) {
        val live = trackIds.distinct()
            .mapNotNull { id -> trackDao.getAnyById(id)?.takeIf { track -> track.deletedAt == null } }
        DeletePreview(
            trackCount = live.size,
            playlistCount = live
                .flatMap { track -> playlistDao.playlistIdsForTrack(track.id) }
                .distinct()
                .size,
            deviceAvailable = live.isNotEmpty() && live.all { track ->
                (track.baseRevision ?: 0) > 0 && !track.dirty
            },
        )
    }

    suspend fun delete(trackId: String, scope: DeleteScope): DeleteResult =
        withContext(Dispatchers.IO) {
            val track = trackDao.getAnyById(trackId)
                ?.takeIf { candidate -> candidate.deletedAt == null }
                ?: return@withContext DeleteResult.Missing

            when (scope) {
                DeleteScope.Device -> {
                    // Removal from this device only makes sense when the server
                    // holds a copy of the current audio.
                    if ((track.baseRevision ?: 0) <= 0 || track.dirty) {
                        return@withContext DeleteResult.NotSynced
                    }
                    exclusions.excludeTrack(track.id)
                    DeleteResult.Deleted
                }
                DeleteScope.Everywhere -> {
                    val deleted = if ((track.baseRevision ?: 0) <= 0) {
                        deletion.forget(track.id)
                    } else {
                        deletion.apply(track.id, revision = null, origin = DeletionOrigin.Local)
                    }
                    if (deleted) DeleteResult.Deleted else DeleteResult.Missing
                }
            }
        }

    /**
     * Restores a track within the server's trash window. A delete that has not
     * been pushed is simply undone; a pushed tombstone is restored against its
     * revision. Playlist entries removed by the delete are not recreated.
     */
    suspend fun restore(trackId: String): RestoreResult = withContext(Dispatchers.IO) {
        val track = trackDao.getAnyById(trackId)
            ?.takeIf { candidate -> candidate.deletedAt != null }
            ?: return@withContext RestoreResult.Missing
        val base = track.baseRevision ?: 0

        if (track.dirty || base <= 0) {
            trackDao.upsert(
                track.copy(
                    deletedAt = null,
                    updatedAt = clock.now(),
                    dirty = true,
                    downloadHash = null,
                ),
            )
            mirror.request()
            return@withContext RestoreResult.Restored
        }

        val mutation = Mutation(
            mutationId = letheUuid5("delete_restore:${track.id}:$base"),
            entityType = EntityType.Track,
            entityId = track.id,
            op = MutationOp.Restore,
            baseRevision = base,
        )
        when (val outcome = pusher.push(listOf(mutation))) {
            is PushOutcome.Failure -> RestoreResult.Failure(outcome.error)
            is PushOutcome.Response -> {
                val result = outcome.results.firstOrNull { item ->
                    item.mutationId == mutation.mutationId
                } ?: return@withContext RestoreResult.Failure(
                    SyncError.InvalidResponse("The server did not acknowledge the restore"),
                )
                when (result.status) {
                    MutationStatus.Conflict -> RestoreResult.Conflict
                    MutationStatus.Error -> RestoreResult.Failure(
                        SyncError.InvalidResponse(
                            result.error ?: "The server rejected the restore",
                        ),
                    )
                    MutationStatus.Applied -> {
                        val revision = result.revision
                            ?: return@withContext RestoreResult.Failure(
                                SyncError.InvalidResponse(
                                    "The server did not return a revision",
                                ),
                            )
                        trackDao.upsert(
                            track.copy(
                                deletedAt = null,
                                updatedAt = clock.now(),
                                baseRevision = revision,
                                dirty = false,
                                downloadHash = null,
                            ),
                        )
                        mirror.request()
                        RestoreResult.Restored
                    }
                }
            }
        }
    }
}
