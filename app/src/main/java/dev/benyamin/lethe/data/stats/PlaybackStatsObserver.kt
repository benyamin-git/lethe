package dev.benyamin.lethe.data.stats

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.library.toTrack
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Bridges the service player to [PlayEventRecorder]. It runs on the service
 * player, not on a UI controller, so playback that continues after the app
 * leaves the foreground is still counted.
 *
 * Playback attempts survive pause/resume. They end when the item changes, the
 * queue stops, the player reports an error, or the service is destroyed. Time
 * is accumulated from elapsed real time while the player reports playing, so
 * a seek moves the position without adding listening time.
 */
@Singleton
class PlaybackStatsObserver @Inject constructor(
    private val trackDao: TrackDao,
    private val recorder: PlayEventRecorder,
) {

    private var player: Player? = null
    private var scope: CoroutineScope? = null
    private var pollJob: Job? = null
    private var activeTrackId: String? = null
    private var attemptReady = false
    private var loadGeneration = 0
    private var lastTickMs = 0L
    private var countingSinceMs = 0L

    fun attach(player: Player, scope: CoroutineScope) {
        detach()
        this.player = player
        this.scope = scope
        player.addListener(listener)
        pollJob = scope.launch {
            lastTickMs = SystemClock.elapsedRealtime()
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                val now = SystemClock.elapsedRealtime()
                val currentPlayer = this@PlaybackStatsObserver.player
                if (currentPlayer != null && currentPlayer.isPlaying && attemptReady) {
                    val from = maxOf(lastTickMs, countingSinceMs)
                    val elapsed = now - from
                    if (elapsed > 0L) {
                        recorder.onProgress(elapsed)
                    }
                }
                lastTickMs = now
            }
        }
        if (player.isPlaying) {
            startCurrent()
        }
    }

    fun detach() {
        pollJob?.cancel()
        pollJob = null
        player?.removeListener(listener)
        player = null
        scope = null
        endAttempt(completed = false)
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val completed = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            endAttempt(completed)
            if (mediaItem != null && player?.playWhenReady == true) {
                start(mediaItem)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying && !attemptReady) {
                startCurrent()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_ENDED -> endAttempt(completed = true)
                Player.STATE_IDLE -> {
                    if (player?.playWhenReady != true) {
                        endAttempt(completed = false)
                    }
                }
                Player.STATE_BUFFERING, Player.STATE_READY -> Unit
                else -> Unit
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            endAttempt(completed = false)
        }
    }

    private fun startCurrent() {
        player?.currentMediaItem?.let { mediaItem -> start(mediaItem) }
    }

    private fun start(mediaItem: MediaItem) {
        val currentScope = scope ?: return
        val trackId = mediaItem.mediaId
        if (activeTrackId == trackId) {
            return
        }

        val generation = ++loadGeneration
        activeTrackId = trackId
        attemptReady = false
        val positionMs = player?.currentPosition ?: 0L
        currentScope.launch {
            val track = trackDao.getById(trackId)?.toTrack() ?: return@launch
            if (generation != loadGeneration) {
                return@launch
            }
            if (player?.currentMediaItem?.mediaId != trackId) {
                return@launch
            }
            recorder.onTrackStarted(track, positionMs)
            attemptReady = true
            countingSinceMs = SystemClock.elapsedRealtime()
        }
    }

    private fun endAttempt(completed: Boolean) {
        loadGeneration++
        attemptReady = false
        activeTrackId = null
        if (completed) {
            recorder.onTrackCompleted()
        } else {
            recorder.onTrackStopped()
        }
    }

    private companion object {
        const val POLL_INTERVAL_MS = 500L
    }
}
