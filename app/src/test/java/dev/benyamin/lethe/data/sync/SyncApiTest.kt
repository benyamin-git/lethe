package dev.benyamin.lethe.data.sync

import java.util.concurrent.TimeUnit
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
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

class SyncApiTest {

    private lateinit var server: MockWebServer
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    private val token = "test-device-token"

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun api(prefix: String = "/lethe"): HttpSyncApi = HttpSyncApi(
        client = OkHttpClient(),
        json = json,
        baseUrl = { server.url(prefix).toString().trimEnd('/') },
        accessToken = token,
    )

    @Test
    fun statusReadsCountsAndSendsTheBearerToken() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body(
                    """
                    {"tracks":12,"playlists":3,"play_events":99,"devices":2,
                     "storage_used_bytes":123456,"quota_bytes":null,"revision":42}
                    """.trimIndent(),
                )
                .build(),
        )

        val status = api().status()

        assertEquals(12, status.tracks)
        assertEquals(3, status.playlists)
        assertEquals(99, status.playEvents)
        assertEquals(2, status.devices)
        assertEquals(123456L, status.storageUsedBytes)
        assertNull(status.quotaBytes)
        assertEquals(42L, status.revision)

        val request = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("/lethe/api/v1/status", request.url.encodedPath)
        assertEquals("Bearer $token", request.headers["Authorization"])
    }

    @Test
    fun versionReadsTheServerVersionWithoutAnApiPrefix() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body("""{"version":"0.1.0","api":"v1"}""")
                .build(),
        )

        val version = api().version()

        assertEquals("0.1.0", version.version)
        assertEquals("v1", version.api)

        val request = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("/lethe/version", request.url.encodedPath)
    }

    @Test
    fun pullParsesTracksPlaylistsAndPlayEvents() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body(
                    """
                    {"changes":[
                      {"entity_type":"track","entity_id":"track-1","revision":3,
                       "deleted":false,"track":{"title":"Song","artist":"Artist",
                       "album":"Album","album_artist":"Album Artist","duration_ms":180000,
                       "format":"flac","relative_path":"Album/Song.flac","file_size":1234}},
                      {"entity_type":"playlist","entity_id":"list-1","revision":4,
                       "deleted":true},
                      {"entity_type":"play_event","entity_id":"event-1","revision":5,
                       "deleted":false,"play_event":{"track_id":"track-1","device_id":"device-1",
                       "played_at":"2026-12-07T10:00:00Z","offset_minutes":0,
                       "duration_ms":180000,"listened_ms":120000,"completed":false,
                       "skipped":false,"title_snapshot":"Song","artist_snapshot":"Artist",
                       "album_snapshot":"Album"}}
                    ],"next_cursor":5,"has_more":false}
                    """.trimIndent(),
                )
                .build(),
        )

        val response = api().pull(cursor = 2, limit = 50)

        assertEquals(3, response.changes.size)
        assertEquals(EntityType.Track, response.changes[0].entityType)
        assertEquals("Song", response.changes[0].track?.title)
        assertEquals(EntityType.Playlist, response.changes[1].entityType)
        assertTrue(response.changes[1].deleted)
        assertEquals(EntityType.PlayEvent, response.changes[2].entityType)
        assertEquals(120000L, response.changes[2].playEvent?.listenedMs)
        assertEquals(5L, response.nextCursor)
        assertFalse(response.hasMore)

        val request = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("/lethe/api/v1/sync", request.url.encodedPath)
        assertEquals("2", request.url.queryParameter("cursor"))
        assertEquals("50", request.url.queryParameter("limit"))
    }

    @Test
    fun pushPostsMutationsAndParsesConflicts() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .body(
                    """
                    {"results":[
                      {"mutation_id":"m1","status":"applied","revision":7},
                      {"mutation_id":"m2","status":"conflict","revision":8,
                       "current":{"entity_type":"track","entity_id":"track-1","revision":8,
                       "deleted":false,"track":{"title":"Server","artist":"Artist",
                       "album":"Album","album_artist":"Album Artist","duration_ms":1,
                       "format":"flac","relative_path":"Album/Song.flac","file_size":1}}}
                    ]}
                    """.trimIndent(),
                )
                .build(),
        )
        val mutation = Mutation(
            mutationId = "m1",
            entityType = EntityType.Track,
            entityId = "track-1",
            op = MutationOp.Upsert,
            baseRevision = 2,
            payload = buildJsonObject { put("title", "Mine") },
        )

        val response = api().push(listOf(mutation))

        assertEquals(MutationStatus.Applied, response.results[0].status)
        assertEquals(7L, response.results[0].revision)
        assertEquals(MutationStatus.Conflict, response.results[1].status)
        assertEquals("Server", response.results[1].current?.track?.title)

        val request = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("POST", request.method)
        assertEquals("/lethe/api/v1/sync/push", request.url.encodedPath)
        val body = request.body?.utf8().orEmpty()
        assertTrue(body.contains("\"mutation_id\":\"m1\""))
        assertTrue(body.contains("\"base_revision\":2"))
    }

    @Test
    fun unauthorizedMapsToTokenRevoked() = runBlocking {
        server.enqueue(MockResponse.Builder().code(401).build())

        val error = failure { api().status() }

        assertEquals(SyncError.TokenRevoked, error)
    }

    @Test
    fun serverErrorsMapToHttpAndBadJsonToInvalidResponse() = runBlocking {
        server.enqueue(MockResponse.Builder().code(500).build())
        assertEquals(SyncError.Http(500), failure { api().status() })

        server.enqueue(MockResponse.Builder().body("not json").build())
        val invalid = failure { api().status() }
        assertTrue(invalid is SyncError.InvalidResponse)
    }

    @Test
    fun networkFailureNeverLeaksTheTokenIntoErrorsOrLogs() = runBlocking {
        val logger = Logger.getLogger("")
        val messages = mutableListOf<String>()
        val handler = object : Handler() {
            override fun publish(record: LogRecord) {
                messages += record.message ?: ""
            }

            override fun flush() = Unit

            override fun close() = Unit
        }
        logger.addHandler(handler)
        logger.level = Level.ALL
        val base = server.url("/lethe").toString()
        server.close()

        val error = failure {
            HttpSyncApi(OkHttpClient(), json, { base }, token).status()
        }

        assertTrue(error is SyncError.Network)
        assertFalse(error.toString().contains(token))
        assertFalse(messages.any { it.contains(token) })
        logger.removeHandler(handler)
    }

    private suspend fun failure(block: suspend () -> Unit): SyncError = try {
        block()
        throw AssertionError("expected a sync failure")
    } catch (error: SyncException) {
        error.error
    }
}
