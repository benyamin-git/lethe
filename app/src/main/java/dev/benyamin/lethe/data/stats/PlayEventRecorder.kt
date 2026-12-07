package dev.benyamin.lethe.data.stats

import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.di.DeviceId
import dev.benyamin.lethe.util.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

/**
 * Buffers one playback attempt in memory and writes a single [PlayEventEntity]
 * when the attempt ends. Listening time is supplied by the caller as elapsed
 * playback time, so seeking never inflates it. The event is created from the
 * track metadata at the moment playback starts, matching the snapshot rule
 * from the design.
 */
@Singleton
class PlayEventRecorder @Inject constructor(
    private val clock: Clock,
    private val repository: PlayEventRepository,
    @DeviceId private val deviceId: String,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pendingWrites = mutableListOf<Job>()
    private var attempt: Attempt? = null

    /**
     * Starts a new attempt. An unfinished attempt is closed as a skip first so
     * a missed stop callback cannot merge two tracks into one event.
     * [positionMs] is the player position reported at the start; it is not
     * counted as listening time because seeking must not influence stats.
     */
    @Suppress("UNUSED_PARAMETER", "SynchronizedFunction")
    @Synchronized
    fun onTrackStarted(track: Track, positionMs: Long) {
        if (attempt != null) {
            finish(completed = false)
        }
        val startedAt = clock.now()
        attempt = Attempt(
            id = UUID.randomUUID().toString(),
            track = track,
            playedAtUtc = startedAt,
            offsetMinutes = offsetMinutesAt(startedAt),
        )
    }

    /** Adds elapsed playback time. Pauses and seeks are not reported here. */
    @Synchronized
    fun onProgress(listenedMs: Long) {
        val current = attempt ?: return
        if (listenedMs <= 0L) {
            return
        }
        val duration = current.track.durationMs.coerceAtLeast(0L)
        current.listenedMs = if (duration > 0L) {
            (current.listenedMs + listenedMs).coerceAtMost(duration)
        } else {
            current.listenedMs + listenedMs
        }
    }

    /** Ends the attempt before completion; the threshold decides skip or play. */
    @Synchronized
    fun onTrackStopped() {
        finish(completed = false)
    }

    /** Ends the attempt at its natural end; the full duration is recorded. */
    @Synchronized
    fun onTrackCompleted() {
        finish(completed = true)
    }

    /**
     * Waits for queued database writes. Instrumented playback tests use this
     * instead of guessing how long Room needs to apply the insert.
     */
    internal suspend fun awaitPendingWrites() {
        while (true) {
            val jobs = synchronized(pendingWrites) { pendingWrites.toList() }
            if (jobs.isEmpty()) {
                return
            }
            jobs.joinAll()
            synchronized(pendingWrites) {
                pendingWrites.removeAll { job -> job.isCompleted }
            }
        }
    }

    private fun finish(completed: Boolean) {
        val current = attempt ?: return
        attempt = null

        val duration = current.track.durationMs.coerceAtLeast(0L)
        val listened = if (completed) {
            duration
        } else {
            current.listenedMs.coerceIn(0L, duration.takeIf { it > 0L } ?: Long.MAX_VALUE)
        }
        val event = PlayEventEntity(
            id = current.id,
            trackId = current.track.id,
            deviceId = deviceId,
            playedAtUtc = current.playedAtUtc,
            offsetMinutes = current.offsetMinutes,
            durationMs = duration,
            listenedMs = listened,
            completed = completed,
            skipped = !completed && listened < qualificationThresholdMs(duration),
            titleSnapshot = current.track.title,
            artistSnapshot = current.track.artist,
            albumSnapshot = current.track.album,
            genreSnapshot = current.track.genre,
            artworkHashSnapshot = current.track.artworkHash,
            createdAt = current.playedAtUtc,
            synced = false,
        )
        persist(event)
    }

    private fun persist(event: PlayEventEntity) {
        val job = scope.launch { repository.record(event) }
        synchronized(pendingWrites) {
            pendingWrites.removeAll { pending -> pending.isCompleted }
            pendingWrites += job
        }
    }

    private fun offsetMinutesAt(epochMillis: Long): Int =
        ZoneId.systemDefault()
            .rules
            .getOffset(Instant.ofEpochMilli(epochMillis))
            .totalSeconds
            .div(60)

    private data class Attempt(
        val id: String,
        val track: Track,
        val playedAtUtc: Long,
        val offsetMinutes: Int,
        var listenedMs: Long = 0L,
    )

    companion object {
        /** 50% of the track, capped at four minutes. */
        fun qualificationThresholdMs(durationMs: Long): Long =
            minOf(
                (durationMs / 2).coerceAtLeast(0L),
                FOUR_MINUTES_MS,
            )

        private const val FOUR_MINUTES_MS = 4L * 60L * 1_000L
    }
}
