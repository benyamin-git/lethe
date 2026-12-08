package dev.benyamin.lethe.data.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.benyamin.lethe.data.settings.safeData
import dev.benyamin.lethe.di.SyncDataStore
import dev.benyamin.lethe.util.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class SyncPhase { Idle, Pulling, Uploading, Pushing, Finished }

enum class SyncOutcome { None, Success, Partial, Failure }

/** One sync pass, persisted so progress survives the app being closed. */
@Serializable
data class SyncProgress(
    val running: Boolean = false,
    val phase: SyncPhase = SyncPhase.Idle,
    val filesDone: Int = 0,
    val filesTotal: Int = 0,
    val bytesDone: Long = 0L,
    val bytesTotal: Long = 0L,
    val startedAt: Long? = null,
    val updatedAt: Long = 0L,
    val finishedAt: Long? = null,
    val outcome: SyncOutcome = SyncOutcome.None,
    val message: String? = null,
)

/**
 * A run that stopped reporting for this long is treated as interrupted, so a
 * crash cannot leave the UI stuck on "Syncing" forever.
 */
internal const val SYNC_STALE_AFTER_MS = 30 * 60 * 1000L

internal fun SyncProgress.ifInterrupted(now: Long): SyncProgress =
    if (running && now - updatedAt > SYNC_STALE_AFTER_MS) {
        copy(
            running = false,
            phase = SyncPhase.Finished,
            outcome = SyncOutcome.Failure,
            message = "Interrupted",
        )
    } else {
        this
    }

/** Progress hooks used by [SyncEngine] while a pass is running. */
interface SyncProgressSink {
    suspend fun phase(phase: SyncPhase)

    suspend fun upload(filesDone: Int, filesTotal: Int, bytesDone: Long, bytesTotal: Long)

    companion object {
        val None: SyncProgressSink = object : SyncProgressSink {
            override suspend fun phase(phase: SyncPhase) = Unit

            override suspend fun upload(
                filesDone: Int,
                filesTotal: Int,
                bytesDone: Long,
                bytesTotal: Long,
            ) = Unit
        }
    }
}

@Singleton
class SyncProgressStore @Inject constructor(
    @SyncDataStore private val dataStore: DataStore<Preferences>,
    private val json: Json,
    private val clock: Clock,
) : SyncProgressSink {

    private val mutex = Mutex()

    val progress: Flow<SyncProgress> = dataStore.safeData().map { preferences ->
        decode(preferences).ifInterrupted(clock.now())
    }

    suspend fun start() = update { current ->
        // A second worker that waits for the engine mutex must not reset the
        // phase or the byte counts of the pass that is already running.
        if (current.running) {
            current
        } else {
            SyncProgress(
                running = true,
                phase = SyncPhase.Pulling,
                startedAt = clock.now(),
            )
        }
    }

    suspend fun current(): SyncProgress = progress.first()

    suspend fun finish(outcome: SyncOutcome, message: String?) = update { current ->
        current.copy(
            running = false,
            phase = SyncPhase.Finished,
            finishedAt = clock.now(),
            outcome = outcome,
            message = message,
        )
    }

    override suspend fun phase(phase: SyncPhase) = update { current ->
        current.copy(running = true, phase = phase)
    }

    override suspend fun upload(
        filesDone: Int,
        filesTotal: Int,
        bytesDone: Long,
        bytesTotal: Long,
    ) = update { current ->
        current.copy(
            running = true,
            filesDone = filesDone,
            filesTotal = filesTotal,
            bytesDone = bytesDone,
            bytesTotal = bytesTotal,
        )
    }

    private suspend fun update(transform: (SyncProgress) -> SyncProgress): Unit =
        mutex.withLock {
            val current = decode(dataStore.safeData().first())
            dataStore.edit { preferences ->
                preferences[KEY] = json.encodeToString(
                    transform(current).copy(updatedAt = clock.now()),
                )
            }
        }

    private fun decode(preferences: Preferences): SyncProgress =
        preferences[KEY]?.let { stored ->
            runCatching { json.decodeFromString<SyncProgress>(stored) }.getOrNull()
        } ?: SyncProgress()

    private companion object {
        val KEY = stringPreferencesKey("progress")
    }
}
