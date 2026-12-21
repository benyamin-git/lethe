package dev.benyamin.lethe.data

import androidx.paging.PagingSource
import androidx.paging.PagingState
import dev.benyamin.lethe.data.db.dao.AlbumSummaryRow
import dev.benyamin.lethe.data.db.dao.ArtistSummaryRow
import dev.benyamin.lethe.data.db.dao.BlobTrashDao
import dev.benyamin.lethe.data.db.dao.DownloadDao
import dev.benyamin.lethe.data.db.dao.ExclusionDao
import dev.benyamin.lethe.data.db.dao.FolderDao
import dev.benyamin.lethe.data.db.dao.GenreSummaryRow
import dev.benyamin.lethe.data.db.dao.PlayEventDao
import dev.benyamin.lethe.data.db.dao.PlaylistDao
import dev.benyamin.lethe.data.db.dao.PlaylistSummaryRow
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.dao.TrackFtsDao
import dev.benyamin.lethe.data.db.dao.TrackRecord
import dev.benyamin.lethe.data.db.entity.BlobTrashEntity
import dev.benyamin.lethe.data.db.entity.DownloadItemEntity
import dev.benyamin.lethe.data.db.entity.ExclusionEntity
import dev.benyamin.lethe.data.db.entity.FolderEntity
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class FakeTrackDao(
    var records: List<TrackRecord> = emptyList(),
    var recentRecords: List<TrackRecord> = emptyList(),
) : TrackDao {
    var lastSort: Int? = null
    var lastGenre: String? = null
    var lastFormat: String? = null
    var lastAvailability: Int? = null
    var lastRecentLimit: Int? = null
    var albumSummaries: List<AlbumSummaryRow> = emptyList()
    var artistSummaries: List<ArtistSummaryRow> = emptyList()
    var genreSummaries: List<GenreSummaryRow> = emptyList()
    var albumTrackRecords: List<TrackRecord> = emptyList()
    var artistTrackRecords: List<TrackRecord> = emptyList()
    var artistAlbumRows: List<AlbumSummaryRow> = emptyList()
    var genreTrackRecords: List<TrackRecord> = emptyList()
    var folderTrackRecords: List<TrackRecord> = emptyList()
    var relativePaths: List<String> = emptyList()
    var lastAlbumKey: String? = null
    var lastArtistTracks: String? = null
    var lastArtistAlbums: String? = null
    var lastGenreTracks: String? = null
    var lastFolderTracks: String? = null
    var storedById: MutableMap<String, TrackEntity> = mutableMapOf()
    var lastUpserted: TrackEntity? = null

    override fun observeById(id: String): Flow<TrackEntity?> = flowOf(storedById[id])
    override suspend fun getById(id: String): TrackEntity? =
        storedById[id]?.takeIf { track -> track.deletedAt == null }
    override suspend fun getAnyById(id: String): TrackEntity? = storedById[id]
    override fun observeDirty(): Flow<List<TrackEntity>> =
        flowOf(storedById.values.filter { track -> track.dirty })
    override suspend fun getDirty(): List<TrackEntity> =
        storedById.values.filter { track -> track.dirty }
    override fun observeAll(): Flow<List<TrackEntity>> = flowOf(storedById.values.toList())
    override fun observeRecentlyAdded(limit: Int): Flow<List<TrackRecord>> {
        lastRecentLimit = limit
        return flowOf(recentRecords)
    }
    override fun observeCount(): Flow<Int> = flowOf(storedById.size)
    override fun observeLibrarySize(): Flow<Long> =
        flowOf(storedById.values.filter { it.filePath.isNotBlank() }.sumOf { it.fileSize })
    var getAnyByBlobHashDelayMs: Long = 0
    override suspend fun getAnyByBlobHash(hash: String): TrackEntity? {
        if (getAnyByBlobHashDelayMs > 0) {
            delay(getAnyByBlobHashDelayMs)
        }
        return storedById.values.firstOrNull { it.blobHash == hash && it.deletedAt == null }
    }
    override suspend fun getLiveYouTubeIds(): List<String> =
        storedById.values
            .filter { track -> track.deletedAt == null && track.youtubeId != null }
            .mapNotNull { track -> track.youtubeId }
    override suspend fun getLiveByYouTubeId(youtubeId: String): TrackEntity? =
        storedById.values.firstOrNull { track ->
            track.deletedAt == null && track.youtubeId == youtubeId
        }
    override suspend fun countLiveByBlobHash(hash: String): Int =
        storedById.values.count { track -> track.blobHash == hash && track.deletedAt == null }
    override suspend fun getPendingDownloads(): List<TrackEntity> =
        storedById.values.filter { track ->
            track.downloadHash != null && track.deletedAt == null
        }
    override suspend fun getByIds(ids: List<String>): List<TrackEntity> =
        ids.mapNotNull { id -> storedById[id] }
    override suspend fun upsert(track: TrackEntity) {
        storedById[track.id] = track
        lastUpserted = track
    }
    override suspend fun upsertAll(tracks: List<TrackEntity>) {
        tracks.forEach { track -> storedById[track.id] = track }
    }

    override suspend fun markSynced(id: String, revision: Long, updatedAt: Long) {
        val track = storedById[id] ?: return
        if (track.updatedAt == updatedAt) {
            storedById[id] = track.copy(baseRevision = revision, dirty = false)
        }
    }

    override suspend fun applyRemoteDelete(id: String, deletedAt: Long, revision: Long) {
        storedById[id]?.let { track ->
            storedById[id] = track.copy(
                deletedAt = deletedAt,
                updatedAt = deletedAt,
                baseRevision = revision,
                dirty = false,
            )
        }
    }

    override suspend fun markDeleted(id: String, deletedAt: Long) {
        storedById[id]?.let { track ->
            storedById[id] = track.copy(
                deletedAt = deletedAt,
                updatedAt = deletedAt,
                dirty = true,
            )
        }
    }

    override fun pagingSource(
        sort: Int,
        genre: String?,
        format: String?,
        availability: Int?,
    ): PagingSource<Int, TrackRecord> {
        lastSort = sort
        lastGenre = genre
        lastFormat = format
        lastAvailability = availability
        return FakePagingSource(records)
    }

    override fun observeAlbumSummaries(): Flow<List<AlbumSummaryRow>> = flowOf(albumSummaries)
    override fun observeArtistSummaries(): Flow<List<ArtistSummaryRow>> = flowOf(artistSummaries)
    override fun observeGenreSummaries(): Flow<List<GenreSummaryRow>> = flowOf(genreSummaries)

    override fun observeAlbumTracks(key: String): Flow<List<TrackRecord>> {
        lastAlbumKey = key
        return flowOf(albumTrackRecords)
    }

    override fun observeArtistTracks(artist: String): Flow<List<TrackRecord>> {
        lastArtistTracks = artist
        return flowOf(artistTrackRecords)
    }

    override fun observeArtistAlbums(artist: String): Flow<List<AlbumSummaryRow>> {
        lastArtistAlbums = artist
        return flowOf(artistAlbumRows)
    }

    override fun observeGenreTracks(genre: String): Flow<List<TrackRecord>> {
        lastGenreTracks = genre
        return flowOf(genreTrackRecords)
    }

    override fun observeFolderTracks(folderPath: String): Flow<List<TrackRecord>> {
        lastFolderTracks = folderPath
        return flowOf(folderTrackRecords)
    }

    override fun observeFavourites(): Flow<List<TrackRecord>> = flowOf(
        storedById.values
            .filter { track -> track.favourite && track.deletedAt == null }
            .sortedBy { track -> track.title.lowercase() }
            .map { track ->
                TrackRecord(
                    track = track,
                    isExcluded = false,
                    isMissing = track.filePath.isBlank(),
                )
            },
    )

    override fun observeFavouriteCount(): Flow<Int> = flowOf(
        storedById.values.count { track -> track.favourite && track.deletedAt == null },
    )

    override fun observeFavouriteIds(): Flow<List<String>> = flowOf(
        storedById.values
            .filter { track -> track.favourite && track.deletedAt == null }
            .map { track -> track.id },
    )

    override suspend fun setFavourite(id: String, favourite: Boolean, updatedAt: Long) {
        storedById[id]?.takeIf { track -> track.deletedAt == null }?.let { track ->
            storedById[id] = track.copy(
                favourite = favourite,
                updatedAt = updatedAt,
                dirty = true,
            )
        }
    }

    override suspend fun getRelativePaths(): List<String> = relativePaths

    override suspend fun getIdsUnderFolder(folder: String): List<String> =
        storedById.values
            .filter { track ->
                track.deletedAt == null && track.relativePath.startsWith("$folder/")
            }
            .map { track -> track.id }

    override suspend fun deletePlaylistItems(ids: List<String>) = Unit
    override suspend fun deleteQueueItems(ids: List<String>) = Unit
    override suspend fun deleteExclusions(ids: List<String>) = Unit
    override suspend fun clearDeletedPlayerItem(ids: List<String>) = Unit
    override suspend fun deleteRows(ids: List<String>) {
        ids.forEach { id -> storedById.remove(id) }
    }
}

class FakeDownloadDao(initialItems: List<DownloadItemEntity> = emptyList()) : DownloadDao {

    val items: MutableMap<String, DownloadItemEntity> =
        LinkedHashMap<String, DownloadItemEntity>().apply {
            initialItems.forEach { item -> put(item.id, item) }
        }
    private val state = MutableStateFlow(initialItems)

    private fun publish() {
        state.value = items.values.toList()
    }

    override fun observeActive(): Flow<List<DownloadItemEntity>> = state.map { list ->
        list.filter { item ->
            item.status in ACTIVE_STATUSES
        }.sortedWith(compareBy({ item -> item.createdAt }, { item -> item.id }))
    }

    override fun observeRecent(limit: Int): Flow<List<DownloadItemEntity>> = state.map { list ->
        list.filter { item -> item.status == "Completed" }
            .sortedByDescending { item -> item.completedAt ?: Long.MIN_VALUE }
            .take(limit)
    }

    override fun observeBatchItems(batchId: String): Flow<List<DownloadItemEntity>> =
        state.map { list -> list.filter { item -> item.batchId == batchId } }

    override suspend fun getById(id: String): DownloadItemEntity? = items[id]

    override suspend fun getNextQueued(): DownloadItemEntity? = items.values
        .filter { item -> item.status == "Queued" }
        .minWithOrNull(compareBy({ item -> item.createdAt }, { item -> item.id }))

    override suspend fun insertAll(items: List<DownloadItemEntity>) {
        items.forEach { item -> this.items[item.id] = item }
        publish()
    }

    override suspend fun upsert(item: DownloadItemEntity) {
        items[item.id] = item
        publish()
    }

    override suspend fun deleteById(id: String) {
        items.remove(id)
        publish()
    }

    override suspend fun deleteByIds(ids: List<String>) {
        ids.forEach { id -> items.remove(id) }
        publish()
    }

    override suspend fun deleteCompleted() {
        items.values.removeAll { item -> item.status == "Completed" }
        publish()
    }

    override suspend fun deleteByTrackIds(trackIds: List<String>) {
        val ids = trackIds.toSet()
        items.values.removeAll { item -> item.trackId in ids }
        publish()
    }

    override suspend fun pruneCompleted(keep: Int, keepBatchId: String?) {
        val keepIds = items.values
            .filter { item -> item.status == "Completed" }
            .sortedWith(
                compareByDescending<DownloadItemEntity> { item ->
                    item.completedAt ?: Long.MIN_VALUE
                }.thenByDescending { item -> item.id },
            )
            .take(keep)
            .map { item -> item.id }
            .toSet()
        items.values.removeAll { item ->
            item.status == "Completed" &&
                (keepBatchId == null || item.batchId != keepBatchId) &&
                item.id !in keepIds
        }
        publish()
    }

    override suspend fun deleteActive() {
        items.values.removeAll { item -> item.status != "Completed" }
        publish()
    }

    override suspend fun resetInFlight(now: Long) {
        items.keys.toList().forEach { id ->
            val item = items.getValue(id)
            if (item.status in IN_FLIGHT_STATUSES) {
                items[id] = item.copy(
                    status = "Queued",
                    progress = 0,
                    etaSeconds = null,
                    errorKind = null,
                    startedAt = null,
                    updatedAt = now,
                )
            }
        }
        publish()
    }

    private companion object {
        val ACTIVE_STATUSES = setOf(
            "Queued",
            "Downloading",
            "Converting",
            "Importing",
            "Failed",
        )
        val IN_FLIGHT_STATUSES = setOf("Downloading", "Converting", "Importing")
    }
}

class FakePlaylistDao(
    var summaries: List<PlaylistSummaryRow> = emptyList(),
    var searchResults: List<PlaylistSummaryRow> = emptyList(),
) : PlaylistDao {
    var lastPattern: String? = null
    var lastLimit: Int? = null
    val playlists = linkedMapOf<String, PlaylistEntity>()
    val items = mutableMapOf<String, MutableList<PlaylistItemEntity>>()

    override fun observeAll(): Flow<List<PlaylistEntity>> =
        flowOf(playlists.values.filter { playlist -> playlist.deletedAt == null })

    override fun observeById(id: String): Flow<PlaylistEntity?> =
        flowOf(playlists[id]?.takeIf { playlist -> playlist.deletedAt == null })

    override suspend fun getById(id: String): PlaylistEntity? =
        playlists[id]?.takeIf { playlist -> playlist.deletedAt == null }

    override suspend fun getAnyById(id: String): PlaylistEntity? = playlists[id]

    override fun observeSummaries(): Flow<List<PlaylistSummaryRow>> =
        flowOf(summaries.ifEmpty { derivedSummaries() })

    override suspend fun searchSummaries(pattern: String, limit: Int): List<PlaylistSummaryRow> {
        lastPattern = pattern
        lastLimit = limit
        return searchResults
    }

    override fun observeDirty(): Flow<List<PlaylistEntity>> =
        flowOf(playlists.values.filter { playlist -> playlist.dirty })

    override suspend fun getDirty(): List<PlaylistEntity> =
        playlists.values.filter { playlist -> playlist.dirty }

    override fun observeItems(playlistId: String): Flow<List<PlaylistItemEntity>> =
        flowOf(sortedItems(playlistId))

    override suspend fun getItems(playlistId: String): List<PlaylistItemEntity> =
        sortedItems(playlistId)

    override suspend fun playlistIdsForTrack(trackId: String): List<String> =
        items.filter { (playlistId, entries) ->
            playlists[playlistId]?.deletedAt == null &&
                entries.any { item -> item.trackId == trackId }
        }.keys.toList()

    override suspend fun markDirty(ids: List<String>, now: Long) {
        ids.forEach { id ->
            playlists[id]?.let { playlist ->
                playlists[id] = playlist.copy(updatedAt = now, dirty = true)
            }
        }
    }

    override suspend fun deleteItemsForTrack(trackId: String) {
        items.values.forEach { entries ->
            entries.removeAll { item -> item.trackId == trackId }
        }
    }

    override suspend fun upsert(playlist: PlaylistEntity) {
        playlists[playlist.id] = playlist
    }

    override suspend fun upsertItems(items: List<PlaylistItemEntity>) {
        items.forEach { item ->
            val playlistItems = this.items.getOrPut(item.playlistId) { mutableListOf() }
            playlistItems.removeAll { existing -> existing.id == item.id }
            playlistItems += item
        }
    }

    override suspend fun clearItems(playlistId: String) {
        items[playlistId]?.clear()
    }

    override suspend fun reassignTrack(fromTrackId: String, toTrackId: String) {
        items.values.forEach { playlistItems ->
            playlistItems.replaceAll { item ->
                if (item.trackId == fromTrackId) item.copy(trackId = toTrackId) else item
            }
        }
    }

    override suspend fun deleteItem(itemId: String) {
        items.values.forEach { playlistItems ->
            playlistItems.removeAll { item -> item.id == itemId }
        }
    }

    override suspend fun updateItemPosition(itemId: String, position: Double) {
        items.values.forEach { playlistItems ->
            playlistItems.replaceAll { item ->
                if (item.id == itemId) item.copy(position = position) else item
            }
        }
    }

    override suspend fun markDeleted(id: String, deletedAt: Long) {
        val existing = playlists[id] ?: return
        playlists[id] = existing.copy(
            deletedAt = deletedAt,
            updatedAt = deletedAt,
            dirty = true,
        )
    }

    override suspend fun markSynced(id: String, revision: Long, updatedAt: Long) {
        val existing = playlists[id] ?: return
        if (existing.updatedAt == updatedAt) {
            playlists[id] = existing.copy(baseRevision = revision, dirty = false)
        }
    }

    override suspend fun applyRemoteDelete(id: String, deletedAt: Long, revision: Long) {
        val existing = playlists[id] ?: return
        playlists[id] = existing.copy(
            deletedAt = deletedAt,
            updatedAt = deletedAt,
            baseRevision = revision,
            dirty = false,
        )
    }

    private fun sortedItems(playlistId: String): List<PlaylistItemEntity> =
        items[playlistId].orEmpty().sortedBy { item -> item.position }

    private fun derivedSummaries(): List<PlaylistSummaryRow> = playlists.values
        .filter { playlist -> playlist.deletedAt == null }
        .sortedBy { playlist -> playlist.name.lowercase() }
        .map { playlist ->
            PlaylistSummaryRow(
                playlist = playlist,
                trackCount = items[playlist.id].orEmpty().size,
                totalDurationMs = 0L,
                artworkHashes = null,
            )
        }
}

class FakeFolderDao(
    var folders: List<FolderEntity> = emptyList(),
) : FolderDao {
    var lastReplaced: List<FolderEntity> = emptyList()

    override fun observeAll(): Flow<List<FolderEntity>> = flowOf(folders)
    override fun observeTopLevel(): Flow<List<FolderEntity>> =
        flowOf(folders.filter { !it.path.contains('/') })
    override fun observeByPath(path: String): Flow<FolderEntity?> =
        flowOf(folders.firstOrNull { it.path == path })
    override fun observeChildren(parent: String): Flow<List<FolderEntity>> = flowOf(
        folders.filter { folder ->
            folder.path.startsWith("$parent/") &&
                !folder.path.removePrefix("$parent/").contains('/')
        },
    )
    override suspend fun getAll(): List<FolderEntity> = folders
    override suspend fun getByPath(path: String): FolderEntity? =
        folders.firstOrNull { it.path == path }
    override suspend fun upsert(folder: FolderEntity) {
        folders = folders.filterNot { it.path == folder.path } + folder
    }
    override suspend fun upsertAll(folders: List<FolderEntity>) {
        val updated = this.folders.associateBy { it.path }.toMutableMap()
        folders.forEach { updated[it.path] = it }
        this.folders = updated.values.toList()
    }
    override suspend fun deleteAll() {
        folders = emptyList()
    }
    override suspend fun replaceAll(folders: List<FolderEntity>) {
        lastReplaced = folders
        deleteAll()
        upsertAll(folders)
    }
}

class FakeTrackFtsDao(
    var songs: List<TrackRecord> = emptyList(),
    var albums: List<AlbumSummaryRow> = emptyList(),
    var artists: List<ArtistSummaryRow> = emptyList(),
    var genres: List<GenreSummaryRow> = emptyList(),
) : TrackFtsDao {
    var lastMatchQuery: String? = null
    var lastStartsWith: String? = null
    var lastContains: String? = null
    var lastLimit: Int? = null
    var lastAlbumMatch: String? = null
    var lastArtistMatch: String? = null
    var lastGenreMatch: String? = null

    override suspend fun searchSongs(
        matchQuery: String,
        startsWith: String,
        contains: String,
        limit: Int,
    ): List<TrackRecord> {
        lastMatchQuery = matchQuery
        lastStartsWith = startsWith
        lastContains = contains
        lastLimit = limit
        return songs
    }

    override suspend fun searchAlbums(
        matchQuery: String,
        limit: Int,
    ): List<AlbumSummaryRow> {
        lastAlbumMatch = matchQuery
        return albums
    }

    override suspend fun searchArtists(
        matchQuery: String,
        limit: Int,
    ): List<ArtistSummaryRow> {
        lastArtistMatch = matchQuery
        return artists
    }

    override suspend fun searchGenres(
        matchQuery: String,
        limit: Int,
    ): List<GenreSummaryRow> {
        lastGenreMatch = matchQuery
        return genres
    }
}

class FakePagingSource(
    private val records: List<TrackRecord>,
) : PagingSource<Int, TrackRecord>() {

    override fun getRefreshKey(state: PagingState<Int, TrackRecord>): Int? = null

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, TrackRecord> =
        LoadResult.Page(
            data = records,
            prevKey = null,
            nextKey = null,
        )
}

class FakePlayEventDao : PlayEventDao {

    val events: MutableList<PlayEventEntity> = mutableListOf()

    override suspend fun insert(event: PlayEventEntity) {
        events.removeAll { saved -> saved.id == event.id }
        events += event
    }

    override suspend fun insertAll(events: List<PlayEventEntity>) {
        events.forEach { event -> insert(event) }
    }

    override fun observeAll(): Flow<List<PlayEventEntity>> =
        flowOf(events.sortedByDescending { event -> event.playedAtUtc })

    override fun observeForTrack(trackId: String): Flow<List<PlayEventEntity>> =
        flowOf(
            events
                .filter { event -> event.trackId == trackId }
                .sortedBy { event -> event.playedAtUtc },
        )

    override suspend fun reassignTrack(fromTrackId: String, toTrackId: String) {
        events.replaceAll { event ->
            if (event.trackId == fromTrackId) event.copy(trackId = toTrackId) else event
        }
    }

    override suspend fun unsynced(): List<PlayEventEntity> =
        events.filter { event -> !event.synced }

    override fun observeUnsyncedCount(): Flow<Int> =
        flowOf(events.count { event -> !event.synced })

    override fun observeCount(): Flow<Int> = flowOf(events.size)

    override suspend fun markSynced(ids: List<String>) {
        events.replaceAll { event ->
            if (event.id in ids) event.copy(synced = true) else event
        }
    }

    override suspend fun upsertAll(events: List<PlayEventEntity>) {
        events.forEach { event -> insert(event) }
    }
}

class FakeExclusionDao(
    initial: List<ExclusionEntity> = emptyList(),
) : ExclusionDao {

    private val state = MutableStateFlow(initial)
    val exclusions: List<ExclusionEntity> get() = state.value

    override fun observeAll(): Flow<List<ExclusionEntity>> = state

    override suspend fun getAll(): List<ExclusionEntity> = state.value

    override fun observeIsExcluded(trackId: String): Flow<Boolean> =
        state.map { entries -> entries.any { entry -> entry.trackId == trackId } }

    override suspend fun isExcluded(trackId: String): Boolean =
        state.value.any { entry -> entry.trackId == trackId }

    override suspend fun insert(exclusion: ExclusionEntity) {
        state.update { entries ->
            entries.filterNot { entry -> entry.trackId == exclusion.trackId } + exclusion
        }
    }

    override suspend fun insertAll(exclusions: List<ExclusionEntity>) {
        exclusions.forEach { insert(it) }
    }

    override suspend fun delete(trackId: String) {
        state.update { entries -> entries.filterNot { entry -> entry.trackId == trackId } }
    }

    override suspend fun deleteAll() {
        state.value = emptyList()
    }
}

class FakeBlobTrashDao : BlobTrashDao {
    val rows = linkedMapOf<String, BlobTrashEntity>()

    override suspend fun pending(): List<BlobTrashEntity> =
        rows.values.filter { row -> !row.published }

    override suspend fun insert(trash: BlobTrashEntity) {
        rows[trash.hash] = trash
    }

    override suspend fun insertAll(trash: List<BlobTrashEntity>) {
        trash.forEach { row -> rows[row.hash] = row }
    }

    override suspend fun markPublished(hash: String) {
        rows[hash]?.let { row -> rows[hash] = row.copy(published = true) }
    }

    override suspend fun delete(hash: String) {
        rows.remove(hash)
    }

    override suspend fun deleteAll() {
        rows.clear()
    }
}
