package dev.benyamin.lethe.data.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.Operation
import androidx.work.PeriodicWorkRequest
import dev.benyamin.lethe.data.db.dao.ConflictDao
import dev.benyamin.lethe.data.db.dao.SyncStateDao
import dev.benyamin.lethe.data.db.entity.ConflictEntity
import dev.benyamin.lethe.data.db.entity.SyncStateEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

class InMemoryPreferencesDataStore : DataStore<Preferences> {
    private val state = MutableStateFlow<Preferences>(emptyPreferences())

    override val data: Flow<Preferences> = state

    override suspend fun updateData(
        transform: suspend (Preferences) -> Preferences,
    ): Preferences {
        val next = transform(state.value)
        state.value = next
        return next
    }
}

class MemoryTokenStore(var token: String? = null) : TokenStore {
    override suspend fun get(): String? = token

    override suspend fun put(token: String) {
        this.token = token
    }

    override suspend fun clear() {
        token = null
    }
}

class FakeSyncStateDao : SyncStateDao {
    var state: SyncStateEntity? = null

    override fun get(): Flow<SyncStateEntity?> = flowOf(state)

    override suspend fun getNow(): SyncStateEntity? = state

    override suspend fun upsert(state: SyncStateEntity) {
        this.state = state
    }
}

class FakeConflictDao : ConflictDao {
    val rows = linkedMapOf<String, ConflictEntity>()

    override fun observeCount(): Flow<Int> = flowOf(rows.size)

    override fun observeAll(): Flow<List<ConflictEntity>> = flowOf(rows.values.toList())

    override suspend fun getAll(): List<ConflictEntity> = rows.values.toList()

    override suspend fun get(id: String): ConflictEntity? = rows[id]

    override fun observeById(id: String): Flow<ConflictEntity?> = flowOf(rows[id])

    override suspend fun insert(conflict: ConflictEntity) {
        rows[conflict.id] = conflict
    }

    override suspend fun exists(
        entityType: String,
        entityId: String,
        serverRevision: Long,
    ): Boolean = rows.values.any { conflict ->
        conflict.entityType == entityType &&
            conflict.entityId == entityId &&
            conflict.serverRevision == serverRevision
    }

    override suspend fun conflictedKeys(): List<String> = rows.values
        .map { conflict -> "${conflict.entityType}:${conflict.entityId}" }
        .distinct()

    override suspend fun delete(id: String) {
        rows.remove(id)
    }

    override suspend fun deleteForEntity(entityType: String, entityId: String) {
        rows.values.removeAll { conflict ->
            conflict.entityType == entityType && conflict.entityId == entityId
        }
    }

    override suspend fun deleteAll() {
        rows.clear()
    }
}

class FakeSyncApi(
    var statusHandler: suspend () -> ServerStatus = {
        ServerStatus(
            tracks = 0,
            playlists = 0,
            playEvents = 0,
            devices = 0,
            storageUsedBytes = 0,
            quotaBytes = null,
            revision = 0,
        )
    },
    var versionHandler: suspend () -> ServerVersion = { ServerVersion("0.0.0", "v1") },
    var pullHandler: suspend (Long, Int) -> PullResponse = { cursor, _ ->
        PullResponse(emptyList(), cursor, false)
    },
    var pushHandler: suspend (List<Mutation>) -> PushResponse = { PushResponse(emptyList()) },
) : SyncApi {

    val pulls = mutableListOf<Pair<Long, Int>>()
    val pushes = mutableListOf<List<Mutation>>()

    override suspend fun status(): ServerStatus = statusHandler()

    override suspend fun version(): ServerVersion = versionHandler()

    override suspend fun pull(cursor: Long, limit: Int): PullResponse {
        pulls += cursor to limit
        return pullHandler(cursor, limit)
    }

    override suspend fun push(mutations: List<Mutation>): PushResponse {
        pushes += mutations
        return pushHandler(mutations)
    }
}

class FakeSyncApiFactory(
    var apiForUrl: (String) -> SyncApi = { FakeSyncApi() },
) : SyncApiFactory {

    val requestedUrls = mutableListOf<String>()

    override fun create(baseUrl: String): SyncApi {
        requestedUrls += baseUrl
        return apiForUrl(baseUrl)
    }
}

data class PeriodicCall(
    val name: String,
    val policy: ExistingPeriodicWorkPolicy,
    val request: PeriodicWorkRequest,
)

data class NowCall(
    val name: String,
    val policy: ExistingWorkPolicy,
    val request: OneTimeWorkRequest,
)

class RecordingSyncWorkEnqueuer : SyncWorkEnqueuer {
    val periodic = mutableListOf<PeriodicCall>()
    val now = mutableListOf<NowCall>()

    override fun enqueuePeriodic(
        name: String,
        policy: ExistingPeriodicWorkPolicy,
        request: PeriodicWorkRequest,
    ): Operation? {
        periodic += PeriodicCall(name, policy, request)
        return null
    }

    override fun enqueueNow(
        name: String,
        policy: ExistingWorkPolicy,
        request: OneTimeWorkRequest,
    ): Operation? {
        now += NowCall(name, policy, request)
        return null
    }
}

class RecordingConnectivityObserver : ConnectivitySyncObserver {
    var onAvailable: (() -> Unit)? = null

    val registrations: Int
        get() = if (onAvailable == null) 0 else 1

    override fun observe(onAvailable: () -> Unit) {
        this.onAvailable = onAvailable
    }
}
