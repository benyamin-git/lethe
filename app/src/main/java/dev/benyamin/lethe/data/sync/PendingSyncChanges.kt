package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.data.db.dao.PlayEventDao
import dev.benyamin.lethe.data.db.dao.PlaylistDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Counts local rows that still need to reach the server. */
fun interface PendingSyncChanges {
    fun observe(): Flow<Int>
}

@Singleton
class RoomPendingSyncChanges @Inject constructor(
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    private val playEventDao: PlayEventDao,
) : PendingSyncChanges {

    override fun observe(): Flow<Int> = combine(
        trackDao.observeDirty(),
        playlistDao.observeDirty(),
        playEventDao.observeUnsyncedCount(),
    ) { tracks, playlists, events ->
        tracks.size + playlists.size + events
    }
}
