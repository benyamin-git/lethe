package dev.benyamin.lethe.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.data.sync.BlobTransferClient
import dev.benyamin.lethe.data.sync.HttpSyncApiFactory
import dev.benyamin.lethe.data.sync.ServerConfig
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import dev.benyamin.lethe.data.sync.ServerUrlSelector
import dev.benyamin.lethe.data.sync.SyncStateRepository
import dev.benyamin.lethe.data.sync.TokenStore
import dev.benyamin.lethe.data.sync.TransferResult
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BlobTransferTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    private val clock = Clock { 1_000L }
    private val dataStore = BlobTestPreferencesDataStore()
    private val tokens = BlobTestTokenStore("device-token")
    private val configs = ServerConfigRepository(
        dataStore = dataStore,
        tokenStore = tokens,
        client = OkHttpClient(),
        json = json,
    )
    private val selector = ServerUrlSelector(configs, dataStore, clock)
    private val state = SyncStateRepository(BlobTestSyncStateDao(), clock)

    private lateinit var server: MockWebServer
    private lateinit var transfers: BlobTransferClient

    @Before
    fun setUp() = runBlocking {
        server = MockWebServer()
        server.start()
        configs.save(
            ServerConfig(
                id = "server-1",
                name = "Test",
                urls = listOf(server.url("/").toString().trimEnd('/')),
                deviceName = "Pixel",
            ),
            "device-token",
        )
        transfers = BlobTransferClient(
            apiFactory = HttpSyncApiFactory(OkHttpClient(), json),
            selector = selector,
            configRepository = configs,
            tokenStore = tokens,
            syncState = state,
        )
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun twentyMegabyteDownloadResumesAfterAForcedDisconnect() = runBlocking {
        val total = 20 * 1024 * 1024
        val half = total / 2
        val bytes = ByteArray(total) { index -> (index * 31 and 0xff).toByte() }
        val hash = sha256(bytes)
        val directory = File(
            ApplicationProvider.getApplicationContext<Context>().cacheDir,
            "blob-transfer-test",
        ).apply {
            deleteRecursively()
            mkdirs()
        }
        val destination = File(directory, "track.flac")
        val destinationSeenEarly = AtomicBoolean(false)
        val ranges = CopyOnWriteArrayList<String?>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "HEAD") {
                    return MockResponse.Builder()
                        .code(200)
                        .setHeader("Content-Length", total.toString())
                        .build()
                }
                val range = request.headers["Range"]
                ranges += range
                val start = range
                    ?.removePrefix("bytes=")
                    ?.removeSuffix("-")
                    ?.toIntOrNull()
                    ?: 0
                if (range == null) {
                    if (destination.exists()) {
                        destinationSeenEarly.set(true)
                    }
                    return MockResponse.Builder()
                        .code(200)
                        .setHeader("Content-Length", total.toString())
                        .body(Buffer().write(bytes, 0, half))
                        .build()
                }
                return MockResponse.Builder()
                    .code(206)
                    .setHeader("Content-Length", (total - start).toString())
                    .setHeader("Content-Range", "bytes $start-${bytes.lastIndex}/$total")
                    .body(Buffer().write(bytes, start, total - start))
                    .build()
            }
        }

        val progress = mutableListOf<Pair<Long, Long>>()
        val result = transfers.download(hash, destination) { done, totalBytes ->
            progress += done to totalBytes
        }

        assertEquals(TransferResult.Success(hash, total.toLong()), result)
        assertEquals(listOf(null, "bytes=$half-"), ranges)
        assertFalse(destinationSeenEarly.get())
        assertTrue(destination.readBytes().contentEquals(bytes))
        assertEquals(hash, sha256(destination))
        assertFalse(File(destination.absolutePath + ".part").exists())
        assertEquals(total.toLong(), progress.last().first)
        assertEquals(total.toLong(), progress.last().second)
    }
}

private class BlobTestPreferencesDataStore : DataStore<Preferences> {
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

private class BlobTestTokenStore(private var token: String?) : TokenStore {
    override suspend fun get(): String? = token

    override suspend fun put(token: String) {
        this.token = token
    }

    override suspend fun clear() {
        token = null
    }
}

private class BlobTestSyncStateDao : dev.benyamin.lethe.data.db.dao.SyncStateDao {
    private val current =
        MutableStateFlow<dev.benyamin.lethe.data.db.entity.SyncStateEntity?>(null)

    override fun get(): Flow<dev.benyamin.lethe.data.db.entity.SyncStateEntity?> = current

    override suspend fun getNow(): dev.benyamin.lethe.data.db.entity.SyncStateEntity? =
        current.value

    override suspend fun upsert(entity: dev.benyamin.lethe.data.db.entity.SyncStateEntity) {
        current.value = entity
    }
}
