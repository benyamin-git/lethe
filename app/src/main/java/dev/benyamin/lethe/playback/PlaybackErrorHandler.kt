package dev.benyamin.lethe.playback

import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext

/** Why the player could not start or finish [trackId]. */
sealed interface PlaybackFailure {
    val trackId: String

    data class Missing(override val trackId: String) : PlaybackFailure
    data class Corrupt(override val trackId: String) : PlaybackFailure
    data class HashMismatch(override val trackId: String) : PlaybackFailure
}

/** One-shot notifications for the UI, delivered after a failure is handled. */
sealed interface PlaybackEvent {
    data class Unavailable(val trackId: String) : PlaybackEvent
}

/** What the player should do after the failed item has been marked. */
sealed interface PlaybackRecovery {
    data class SkipTo(val index: Int) : PlaybackRecovery
    data object Stop : PlaybackRecovery
}

/**
 * Classifies a playback error by looking at the file that was supposed to
 * play, marks the track unavailable in Room and tells the caller whether the
 * queue can continue. The player itself never touches the filesystem or the
 * database here, so a bad file cannot stall the queue on its error thread.
 */
@Singleton
class PlaybackErrorHandler @Inject constructor(
    private val trackDao: TrackDao,
    private val clock: Clock,
) {

    private val mutableEvents = MutableSharedFlow<PlaybackEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PlaybackEvent> = mutableEvents.asSharedFlow()

    /**
     * The file is checked before the hash: a deleted file is reported as
     * missing even when ExoPlayer reports a generic I/O error. A readable file
     * that no longer matches its canonical hash is a [PlaybackFailure.HashMismatch];
     * an intact file that still fails to decode is [PlaybackFailure.Corrupt].
     */
    suspend fun classifyFailure(track: Track): PlaybackFailure {
        val file = File(track.filePath)
        if (track.filePath.isBlank() || !file.isFile) {
            return PlaybackFailure.Missing(track.id)
        }

        val actualHash = withContext(Dispatchers.IO) {
            runCatching { sha256(file) }.getOrNull()
        }
        return when {
            actualHash == null -> PlaybackFailure.Corrupt(track.id)
            actualHash != track.blobHash -> PlaybackFailure.HashMismatch(track.id)
            else -> PlaybackFailure.Corrupt(track.id)
        }
    }

    /**
     * A missing file is stored the same way the library scanner stores one:
     * the absolute path is cleared, the timestamp advances and the row becomes
     * dirty so the next sync can report the change. The recovery never wraps
     * from the last item back to the start, otherwise an all-missing queue
     * would retry forever.
     */
    suspend fun handle(
        failure: PlaybackFailure,
        currentIndex: Int,
        itemCount: Int,
    ): PlaybackRecovery {
        runCatching {
            val entity = trackDao.getById(failure.trackId)
            if (entity != null && entity.filePath.isNotEmpty()) {
                trackDao.upsert(
                    entity.copy(
                        filePath = "",
                        updatedAt = clock.now(),
                        dirty = true,
                    ),
                )
            }
        }
        mutableEvents.emit(PlaybackEvent.Unavailable(failure.trackId))

        return if (currentIndex in 0 until itemCount - 1) {
            PlaybackRecovery.SkipTo(currentIndex + 1)
        } else {
            PlaybackRecovery.Stop
        }
    }
}
