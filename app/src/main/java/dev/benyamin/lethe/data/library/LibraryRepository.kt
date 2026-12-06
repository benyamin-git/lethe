package dev.benyamin.lethe.data.library

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import dev.benyamin.lethe.data.db.dao.FolderDao
import dev.benyamin.lethe.data.db.dao.PlaylistDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class LibraryRepository @Inject constructor(
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    private val folderDao: FolderDao,
) {

    fun songs(sort: SongSort, filter: SongFilter): Flow<PagingData<Track>> = Pager(
        PagingConfig(
            pageSize = PAGE_SIZE,
            initialLoadSize = PAGE_SIZE * 2,
            enablePlaceholders = false,
        ),
    ) {
        trackDao.pagingSource(
            sort = sort.ordinal,
            genre = filter.genre,
            format = filter.format?.wireValue,
            availability = filter.availability?.queryKey,
        )
    }.flow.map { pagingData -> pagingData.map { record -> record.toTrack() } }

    fun recentlyAdded(limit: Int): Flow<List<Track>> = trackDao.observeRecentlyAdded(limit)
        .map { rows -> rows.map { it.toTrack() } }

    fun albumTracks(key: String): Flow<List<Track>> = trackDao.observeAlbumTracks(key)
        .map { rows -> rows.map { it.toTrack() } }

    fun artistTracks(artist: String): Flow<List<Track>> = trackDao.observeArtistTracks(artist)
        .map { rows -> rows.map { it.toTrack() } }

    fun artistAlbums(artist: String): Flow<List<AlbumSummary>> =
        trackDao.observeArtistAlbums(artist).map { rows -> rows.map { it.toSummary() } }

    fun genreTracks(genre: String): Flow<List<Track>> = trackDao.observeGenreTracks(genre)
        .map { rows -> rows.map { it.toTrack() } }

    fun folderTracks(path: String): Flow<List<Track>> = trackDao.observeFolderTracks(path)
        .map { rows -> rows.map { it.toTrack() } }

    fun folder(path: String): Flow<FolderSummary?> = folderDao.observeByPath(path)
        .map { folder -> folder?.toSummary() }

    fun subfolders(path: String): Flow<List<FolderSummary>> = folderDao.observeChildren(path)
        .map { rows -> rows.map { it.toSummary() } }

    fun rootFolders(): Flow<List<FolderSummary>> = folderDao.observeTopLevel()
        .map { rows -> rows.map { it.toSummary() } }

    fun albums(): Flow<List<AlbumSummary>> = trackDao.observeAlbumSummaries()
        .map { rows -> rows.map { it.toSummary() } }

    fun artists(): Flow<List<ArtistSummary>> = trackDao.observeArtistSummaries()
        .map { rows -> rows.map { it.toSummary() } }

    fun genres(): Flow<List<GenreSummary>> = trackDao.observeGenreSummaries()
        .map { rows -> rows.map { it.toSummary() } }

    fun playlists(): Flow<List<PlaylistSummary>> = playlistDao.observeSummaries()
        .map { rows -> rows.map { it.toSummary() } }

    fun folders(): Flow<List<FolderSummary>> = rootFolders()

    private companion object {
        const val PAGE_SIZE = 50
    }
}
