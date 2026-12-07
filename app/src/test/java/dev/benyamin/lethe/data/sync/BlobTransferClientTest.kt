package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest

class BlobTransferClientTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    private val dataStore = InMemoryPreferencesDataStore()
    private val tokens = MemoryTokenStore("device-token")
    private val configs = ServerConfigRepository(
        dataStore = dataStore,
        tokenStore = tokens,
        client = OkHttpClient(),
        json = json,
    )
    private val clock = Clock { 1_000L }
    private val selector = ServerUrlSelector(configs, dataStore, clock)
    private val state = SyncStateRepository(FakeSyncStateDao(), clock)

    private lateinit var server: MockWebServer
    private lateinit var transfers: BlobTransferClient

    @Before
    fun setUp() = runBlocking {
        server = MockWebServer()
        server.start()
        configs.save(
            ServerConfig(
                id = "server-1",
                name = "Home",
                urls = listOf(server.url("/").toString()),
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
    fun freshUploadSendsOneChunkAndCompletes() = runBlocking {
        val bytes = "lethe blob content".toByteArray()
        val file = temp.newFile("track.flac").apply { writeBytes(bytes) }
        val hash = sha256(bytes)
        val requests = CopyOnWriteArrayList<RecordedRequest>()
        var offset = 0L
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                return when {
                    request.method == "HEAD" -> MockResponse.Builder().code(404).build()
                    request.url.encodedPath.endsWith("/uploads") -> MockResponse.Builder()
                        .code(201)
                        .body(json.encodeToString(UploadSession("upload-1", 0, false)))
                        .build()
                    request.url.encodedPath.endsWith("/complete") -> MockResponse.Builder()
                        .code(201)
                        .body(json.encodeToString(UploadedBlob(hash, bytes.size.toLong())))
                        .build()
                    request.method == "PATCH" -> {
                        offset += request.body?.size?.toLong() ?: 0
                        MockResponse.Builder()
                            .code(200)
                            .setHeader("Upload-Offset", offset.toString())
                            .body("""{"upload_id":"upload-1","offset":$offset}""")
                            .build()
                    }
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }

        val progress = mutableListOf<Pair<Long, Long>>()
        val result = transfers.upload(hash, file) { done, total ->
            progress += done to total
        }

        assertEquals(TransferResult.Success(hash, bytes.size.toLong()), result)
        assertEquals(bytes.size.toLong(), offset)
        assertEquals(
            listOf("HEAD", "POST", "PATCH", "POST"),
            requests.map { request -> request.method },
        )
        assertEquals("0", requests[2].headers["Upload-Offset"])
        assertEquals(bytes.size.toLong(), progress.last().first)
    }

    @Test
    fun uploadResumesFromTheOffsetReportedByAConflict() = runBlocking {
        val bytes = "0123456789abcdefghij".toByteArray()
        val file = temp.newFile("track.flac").apply { writeBytes(bytes) }
        val hash = sha256(bytes)
        val requests = CopyOnWriteArrayList<RecordedRequest>()
        var offset = 7L
        var conflicts = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                return when {
                    request.method == "HEAD" -> MockResponse.Builder().code(404).build()
                    request.url.encodedPath.endsWith("/uploads") -> MockResponse.Builder()
                        .code(201)
                        .body(json.encodeToString(UploadSession("upload-1", 0, false)))
                        .build()
                    request.url.encodedPath.endsWith("/complete") -> MockResponse.Builder()
                        .code(201)
                        .body(json.encodeToString(UploadedBlob(hash, bytes.size.toLong())))
                        .build()
                    request.method == "PATCH" && conflicts == 0 -> {
                        conflicts++
                        MockResponse.Builder()
                            .code(409)
                            .setHeader("Upload-Offset", "7")
                            .body("""{"code":"offset_mismatch","details":{"offset":7}}""")
                            .build()
                    }
                    request.method == "PATCH" -> {
                        offset += request.body?.size?.toLong() ?: 0
                        MockResponse.Builder()
                            .code(200)
                            .setHeader("Upload-Offset", offset.toString())
                            .body("""{"upload_id":"upload-1","offset":$offset}""")
                            .build()
                    }
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }

        val result = transfers.upload(hash, file)

        assertEquals(TransferResult.Success(hash, bytes.size.toLong()), result)
        val patches = requests.filter { request -> request.method == "PATCH" }
        assertEquals(listOf("0", "7"), patches.map { request -> request.headers["Upload-Offset"] })
        assertEquals(13, patches[1].body?.size)
    }

    @Test
    fun localHashMismatchFailsWithoutTouchingTheNetwork() = runBlocking {
        val file = temp.newFile("track.flac").apply { writeBytes("bytes".toByteArray()) }
        val hash = "0".repeat(64)

        val result = transfers.upload(hash, file)

        assertEquals(
            TransferResult.Failure(hash, SyncError.InvalidResponse(
                "The local file does not match the blob hash",
            )),
            result,
        )
        assertEquals(0, server.requestCount)
    }

    @Test
    fun serverHashMismatchFailsAfterComplete() = runBlocking {
        val bytes = "uploaded bytes".toByteArray()
        val file = temp.newFile("track.flac").apply { writeBytes(bytes) }
        val hash = sha256(bytes)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.method == "HEAD" -> MockResponse.Builder().code(404).build()
                request.url.encodedPath.endsWith("/uploads") -> MockResponse.Builder()
                    .code(201)
                    .body(json.encodeToString(UploadSession("upload-1", 0, false)))
                    .build()
                request.url.encodedPath.endsWith("/complete") -> MockResponse.Builder()
                    .code(201)
                    .body(json.encodeToString(UploadedBlob("f".repeat(64), bytes.size.toLong())))
                    .build()
                else -> MockResponse.Builder()
                    .code(200)
                    .setHeader("Upload-Offset", bytes.size.toString())
                    .body("""{"upload_id":"upload-1","offset":${bytes.size}}""")
                    .build()
            }
        }

        val result = transfers.upload(hash, file)

        assertEquals(
            TransferResult.Failure(
                hash,
                SyncError.InvalidResponse(
                    "The server stored different bytes than were uploaded",
                ),
            ),
            result,
        )
    }

    @Test
    fun downloadResumesFromThePartialFile() = runBlocking {
        val bytes = ByteArray(32) { index -> index.toByte() }
        val hash = sha256(bytes)
        val destination = File(temp.root, "library/track.flac")
        val part = File(destination.absolutePath + ".part").apply {
            parentFile?.mkdirs()
            writeBytes(bytes.copyOfRange(0, 10))
        }
        val ranges = CopyOnWriteArrayList<String?>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "HEAD") {
                    return MockResponse.Builder()
                        .code(200)
                        .setHeader("Content-Length", bytes.size.toString())
                        .build()
                }
                ranges += request.headers["Range"]
                val start = request.headers["Range"]
                    ?.removePrefix("bytes=")
                    ?.removeSuffix("-")
                    ?.toIntOrNull()
                    ?: 0
                return MockResponse.Builder()
                    .code(206)
                    .setHeader("Content-Length", (bytes.size - start).toString())
                    .setHeader("Content-Range", "bytes $start-${bytes.lastIndex}/${bytes.size}")
                    .body(Buffer().write(bytes.copyOfRange(start, bytes.size)))
                    .build()
            }
        }

        val progress = mutableListOf<Pair<Long, Long>>()
        val result = transfers.download(hash, destination) { done, total ->
            progress += done to total
        }

        assertEquals(TransferResult.Success(hash, bytes.size.toLong()), result)
        assertEquals(listOf("bytes=10-"), ranges)
        assertTrue(destination.readBytes().contentEquals(bytes))
        assertFalse(part.exists())
        assertEquals(bytes.size.toLong(), progress.last().first)
    }

    @Test
    fun downloadRetriesOnceAndResumesAfterATruncatedBody() = runBlocking {
        val bytes = ByteArray(20) { index -> (index + 1).toByte() }
        val hash = sha256(bytes)
        val destination = File(temp.root, "track.flac")
        val ranges = CopyOnWriteArrayList<String?>()
        var requests = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "HEAD") {
                    return MockResponse.Builder()
                        .code(200)
                        .setHeader("Content-Length", bytes.size.toString())
                        .build()
                }
                ranges += request.headers["Range"]
                val start = request.headers["Range"]
                    ?.removePrefix("bytes=")
                    ?.removeSuffix("-")
                    ?.toIntOrNull()
                    ?: 0
                requests++
                return if (requests == 1) {
                    MockResponse.Builder()
                        .code(206)
                        .setHeader("Content-Length", bytes.size.toString())
                        .setHeader("Content-Range", "bytes 0-${bytes.lastIndex}/${bytes.size}")
                        .body(Buffer().write(bytes.copyOfRange(0, 8)))
                        .build()
                } else {
                    MockResponse.Builder()
                        .code(206)
                        .setHeader("Content-Length", (bytes.size - start).toString())
                        .setHeader("Content-Range", "bytes $start-${bytes.lastIndex}/${bytes.size}")
                        .body(Buffer().write(bytes.copyOfRange(start, bytes.size)))
                        .build()
                }
            }
        }

        val result = transfers.download(hash, destination)

        assertEquals(TransferResult.Success(hash, bytes.size.toLong()), result)
        assertEquals(listOf(null, "bytes=8-"), ranges)
        assertTrue(destination.readBytes().contentEquals(bytes))
    }

    @Test
    fun downloadRejectsAHashesThatDoNotMatch() = runBlocking {
        val bytes = "wrong bytes".toByteArray()
        val hash = sha256("expected bytes".toByteArray())
        val destination = File(temp.root, "track.flac")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.method == "HEAD") {
                    MockResponse.Builder()
                        .code(200)
                        .setHeader("Content-Length", bytes.size.toString())
                        .build()
                } else {
                    MockResponse.Builder()
                        .code(206)
                        .setHeader("Content-Length", bytes.size.toString())
                        .setHeader("Content-Range", "bytes 0-${bytes.lastIndex}/${bytes.size}")
                        .body(Buffer().write(bytes))
                        .build()
                }
        }

        val result = transfers.download(hash, destination)

        assertEquals(
            TransferResult.Failure(
                hash,
                SyncError.InvalidResponse("The downloaded bytes do not match the blob hash"),
            ),
            result,
        )
        assertFalse(destination.exists())
    }
}
