package dev.benyamin.lethe.data.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ServerConfigRepositoryTest {

    private lateinit var server: MockWebServer
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val data = FakePreferencesDataStore()
    private val tokens = FakeTokenStore()
    private lateinit var repository: ServerConfigRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        repository = ServerConfigRepository(
            dataStore = data,
            tokenStore = tokens,
            client = OkHttpClient(),
            json = json,
        )
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun normalizesTrailingSlashesWhitespaceAndPathPrefixes() {
        assertEquals(
            "https://music.example.com/lethe",
            normalizeServerUrl("  https://music.example.com/lethe/  "),
        )
        assertEquals(
            "https://music.example.com",
            normalizeServerUrl("HTTPS://Music.Example.COM:443/"),
        )
        assertEquals(
            "http://192.168.1.10:7412",
            normalizeServerUrl("http://192.168.1.10:7412/"),
        )
        assertNull(normalizeServerUrl("music.example.com/lethe"))
        assertNull(normalizeServerUrl("ftp://music.example.com"))
        assertNull(normalizeServerUrl("https://user:pass@music.example.com"))
        assertNull(normalizeServerUrl("https://music.example.com?token=secret"))
    }

    @Test
    fun saveNormalizesUrlsAndWritesTheToken() = runBlocking {
        val config = ServerConfig(
            id = "server-1",
            name = "Home",
            urls = listOf(
                " https://Music.Example.com/lethe/ ",
                "https://music.example.com/lethe",
                "bad url",
            ),
            deviceName = "Pixel",
        )

        repository.save(config, "  secret-token  ")

        val saved = repository.config.first()
        assertEquals(listOf("https://music.example.com/lethe"), saved?.urls)
        assertEquals("Home", saved?.name)
        assertEquals("secret-token", tokens.token)
    }

    @Test
    fun testConnectionUsesThePathPrefixAndExplicitToken() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body(
                    """
                    {"tracks":1,"playlists":2,"play_events":3,"devices":1,
                     "storage_used_bytes":4,"quota_bytes":5,"revision":6}
                    """.trimIndent(),
                )
                .build(),
        )

        val result = repository.test(server.url("/lethe/").toString(), "test-token")

        assertTrue(result is TestResult.Success)
        val status = (result as TestResult.Success).status
        assertEquals(1, status.tracks)
        assertEquals(5L, status.quotaBytes)
        assertEquals(6L, status.revision)

        val request = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("/lethe/api/v1/status", request.url.encodedPath)
        assertEquals("Bearer test-token", request.headers["Authorization"])
    }

    @Test
    fun testConnectionMapsARejectedToken() = runBlocking {
        server.enqueue(MockResponse.Builder().code(401).build())

        val result = repository.test(server.url("/").toString(), "revoked")

        assertEquals(
            TestResult.Failure(SyncError.TokenRevoked),
            result,
        )
    }

    @Test
    fun testConnectionRejectsAnInvalidUrlWithoutCallingTheServer() = runBlocking {
        val result = repository.test("not a server", "token")

        assertTrue(result is TestResult.Failure)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun insecureHttpAcknowledgementPersistsAcrossSaves() = runBlocking {
        assertFalse(repository.insecureHttpAcknowledged.first())

        repository.acknowledgeInsecureHttp()
        assertTrue(repository.insecureHttpAcknowledged.first())

        repository.save(
            ServerConfig(
                id = "server-1",
                name = "Home",
                urls = listOf("http://192.168.1.100:7412"),
                deviceName = "Pixel",
            ),
            "token",
        )
        assertTrue(repository.insecureHttpAcknowledged.first())
    }

    @Test
    fun savingANewTokenClearsTheRevokedFlag() = runBlocking {
        repository.markAuthRevoked()
        assertTrue(repository.authRevoked.first())

        repository.save(
            ServerConfig(
                id = "server-1",
                name = "Home",
                urls = listOf("https://lethe.example"),
                deviceName = "Pixel",
            ),
            "new-token",
        )

        assertFalse(repository.authRevoked.first())
    }

    private class FakePreferencesDataStore : DataStore<Preferences> {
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

    private class FakeTokenStore : TokenStore {
        var token: String? = null

        override suspend fun get(): String? = token

        override suspend fun put(token: String) {
            this.token = token
        }

        override suspend fun clear() {
            token = null
        }
    }
}
