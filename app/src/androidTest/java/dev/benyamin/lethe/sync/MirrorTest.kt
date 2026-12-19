package dev.benyamin.lethe.sync

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.ExclusionEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.sync.BlobDownloader
import dev.benyamin.lethe.data.sync.BlobTransferClient
import dev.benyamin.lethe.data.sync.DownloadQueue
import dev.benyamin.lethe.data.sync.FreeSpace
import dev.benyamin.lethe.data.sync.HttpSyncApiFactory
import dev.benyamin.lethe.data.sync.MirrorGate
import dev.benyamin.lethe.data.sync.MirrorManager
import dev.benyamin.lethe.data.sync.MirrorStatus
import dev.benyamin.lethe.data.sync.ServerConfig
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import dev.benyamin.lethe.data.sync.ServerUrlSelector
import dev.benyamin.lethe.data.sync.StoragePreflight
import dev.benyamin.lethe.data.sync.SyncStateRepository
import dev.benyamin.lethe.data.sync.TokenStore
import dev.benyamin.lethe.navigation.LibraryTab
import dev.benyamin.lethe.ui.library.HomeTab
import dev.benyamin.lethe.ui.library.HomeUiState
import dev.benyamin.lethe.ui.library.LibraryActions
import dev.benyamin.lethe.ui.library.LibraryUiState
import dev.benyamin.lethe.ui.settings.SettingsActions
import dev.benyamin.lethe.ui.settings.SettingsScreen
import dev.benyamin.lethe.ui.settings.SettingsUiState
import dev.benyamin.lethe.ui.theme.LetheTheme
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MirrorTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var database: LetheDatabase
    private lateinit var storage: MirrorTestStorage
    private lateinit var mirror: MirrorManager
    private lateinit var server: MockWebServer
    private lateinit var configs: ServerConfigRepository

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    private val now = 1_760_000_000_000L
    private val blobs = mutableMapOf<String, ByteArray>()
    private val downloads = CopyOnWriteArrayList<String>()
    private var freeBytes = 10L * 1024 * 1024 * 1024

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, LetheDatabase::class.java).build()
        storage = MirrorTestStorage(
            File(context.cacheDir, "mirror-test").apply { deleteRecursively() },
        )
        blobs.clear()
        downloads.clear()
        freeBytes = 10L * 1024 * 1024 * 1024

        server = MockWebServer()
        server.dispatcher = dispatcher()
        server.start()

        val dataStore = MirrorPreferencesDataStore()
        val tokens = MirrorTokenStore("device-token")
        configs = ServerConfigRepository(
            dataStore = dataStore,
            tokenStore = tokens,
            client = OkHttpClient(),
            json = json,
        )
        configs.save(
            ServerConfig(
                id = "server-1",
                name = "Test",
                urls = listOf(server.url("/").toString().trimEnd('/')),
                deviceName = "Pixel",
            ),
            "device-token",
        )
        val clock = Clock { now }
        val selector = ServerUrlSelector(configs, dataStore, clock)
        val transfers = BlobTransferClient(
            apiFactory = HttpSyncApiFactory(OkHttpClient(), json),
            selector = selector,
            configRepository = configs,
            tokenStore = tokens,
            syncState = SyncStateRepository(database.syncStateDao(), clock),
        )
        mirror = MirrorManager(
            trackDao = database.trackDao(),
            exclusionDao = database.exclusionDao(),
            storage = storage,
            preflight = StoragePreflight(FreeSpace { freeBytes }),
            downloadQueue = DownloadQueue(
                BlobDownloader { hash, destination, onProgress ->
                    transfers.download(hash, destination, onProgress)
                },
            ),
            gate = MirrorGate { true },
        )
    }

    @After
    fun tearDown() {
        server.close()
        database.close()
    }

    @Test
    fun aFreshDeviceDownloadsEveryMissingBlob() = runBlocking {
        val tracks = listOf("one", "two", "three").map { name -> seedTrack(name) }
        val expectedBytes = tracks.sumOf { track -> track.fileSize }

        val plan = mirror.plan()

        assertEquals(3, plan.missing.size)
        assertEquals(expectedBytes, plan.bytesNeeded)
        assertTrue(plan.canProceed)

        val result = mirror.download(plan)

        assertEquals(3, result.downloaded)
        assertEquals(0, result.failed)
        tracks.forEach { track ->
            val file = storage.fileFor(track.relativePath)
            assertTrue(file.isFile)
            assertEquals(track.blobHash, sha256(file))
            val stored = database.trackDao().getById(track.id)!!
            assertEquals(file.absolutePath, stored.filePath)
            assertEquals(track.blobHash, stored.blobHash)
            assertEquals(null, stored.downloadHash)
        }
        assertEquals(3, downloads.toSet().size)
        assertTrue(mirror.plan().missing.isEmpty())
    }

    @Test
    fun deletingALocalFileMirrorsItAgain() = runBlocking {
        val track = seedTrack("one")
        mirror.download(mirror.plan())
        val file = storage.fileFor(track.relativePath)
        assertTrue(file.delete())

        val plan = mirror.plan()

        assertEquals(listOf(track.blobHash), plan.missing.map { ref -> ref.hash })
        val result = mirror.download(plan)
        assertEquals(1, result.downloaded)
        assertTrue(file.isFile)
        assertEquals(2, downloads.count { hash -> hash == track.blobHash })
    }

    @Test
    fun excludedTracksAreNotMirrored() = runBlocking {
        val included = seedTrack("one")
        val excluded = seedTrack("two")
        database.exclusionDao().insert(ExclusionEntity(trackId = excluded.id, createdAt = now))

        val plan = mirror.plan()

        assertEquals(listOf(included.blobHash), plan.missing.map { ref -> ref.hash })
        mirror.download(plan)
        assertTrue(storage.fileFor(included.relativePath).isFile)
        assertFalse(storage.fileFor(excluded.relativePath).exists())
    }

    @Test
    fun lowStorageBannerSurvivesRestoreUntilSpaceRecovers() {
        val low = MirrorStatus(
            missingBlobs = 3,
            bytesNeeded = 900L,
            freeBytes = 100L,
            shortfallBytes = 800L,
            lowStorage = true,
        )
        var state by mutableStateOf(
            LibraryUiState(
                selectedTab = LibraryTab.Home,
                home = HomeUiState(storage = low),
            ),
        )
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            LetheTheme {
                HomeTab(state = state, actions = libraryActions())
            }
        }

        compose.onNodeWithTag("storage-warning-banner").assertExists()
        compose.onNodeWithTag("storage-warning-dismiss").performClick()
        compose.onNodeWithTag("storage-warning-banner").assertDoesNotExist()

        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        compose.onNodeWithTag("storage-warning-banner").assertDoesNotExist()

        compose.runOnIdle {
            state = state.copy(home = state.home.copy(storage = low.copy(lowStorage = false)))
        }
        compose.waitForIdle()
        compose.runOnIdle {
            state = state.copy(home = state.home.copy(storage = low))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("storage-warning-banner").assertExists()
    }

    @Test
    fun settingsShowsTheStorageWarning() {
        val low = MirrorStatus(
            missingBlobs = 3,
            bytesNeeded = 900L,
            freeBytes = 100L,
            shortfallBytes = 800L,
            lowStorage = true,
        )

        compose.setContent {
            LetheTheme {
                SettingsScreen(
                    state = SettingsUiState(storage = low),
                    actions = settingsActions(),
                )
            }
        }

        compose.onNodeWithTag("settings-screen")
            .performScrollToNode(hasTestTag("settings-storage-warning"))
        compose.onNodeWithTag("settings-storage-warning").assertExists()
    }

    private suspend fun seedTrack(name: String): TrackEntity {
        val bytes = ByteArray(96 * 1024) { index -> ((index * 31) xor name.hashCode()).toByte() }
        val hash = sha256(bytes)
        blobs[hash] = bytes
        val track = TrackEntity(
            id = "track-$name",
            title = "Song $name",
            artist = "Lethe",
            album = "Mirror",
            albumArtist = "Lethe",
            year = 2026,
            trackNo = 1,
            discNo = 1,
            genre = "Test",
            composer = null,
            comment = null,
            durationMs = 1_000L,
            format = "flac",
            sampleRate = 44_100,
            channels = 2,
            bitRate = 900_000,
            relativePath = "Lethe/$name.flac",
            filePath = "",
            fileSize = bytes.size.toLong(),
            blobHash = hash,
            artworkHash = null,
            importedAt = now,
            addedAt = now + blobs.size,
            updatedAt = now,
            lastPlayedAt = null,
            baseRevision = 1,
            dirty = false,
            deletedAt = null,
        )
        database.trackDao().upsert(track)
        return track
    }

    private fun dispatcher(): Dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.url.encodedPath
            if (!path.startsWith("/api/v1/blobs/")) {
                return MockResponse.Builder().code(404).build()
            }
            val hash = path.substringAfterLast('/')
            val bytes = blobs[hash]
                ?: return MockResponse.Builder().code(404).build()
            return if (request.method == "HEAD") {
                MockResponse.Builder()
                    .code(200)
                    .setHeader("Content-Length", bytes.size.toString())
                    .build()
            } else {
                downloads += hash
                MockResponse.Builder()
                    .code(200)
                    .setHeader("Content-Length", bytes.size.toString())
                    .body(okio.Buffer().write(bytes))
                    .build()
            }
        }
    }

    private fun libraryActions(): LibraryActions = LibraryActions(
        selectTab = {},
        playSong = { _, _ -> },
        openAlbum = {},
        openArtist = {},
        openGenre = {},
        openPlaylist = {},
        openFolder = {},
        openStats = {},
        openSearch = {},
        openConflicts = {},
        setSongSort = {},
        setSongFilter = {},
        createPlaylist = { _, _, _ -> },
        openMerge = {},
    )

    private fun settingsActions(): SettingsActions = SettingsActions(
        setTheme = {},
        setFont = {},
        setGlass = {},
        setPauseOnHeadphoneDisconnect = {},
        setKeepScreenOnInNowPlaying = {},
        exportDebugLogs = {},
        rescanLibrary = {},
        openLibraryData = {},
        openStatsData = {},
        openSync = {},
        openConflicts = {},
    )
}

private class MirrorTestStorage(root: File) : LibraryStorage {

    override val musicDir: File = File(root, "music").apply { mkdirs() }
    override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

    override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

    override fun artworkFile(hash: String): File = File(artworkDir, hash)
}

private class MirrorPreferencesDataStore : DataStore<Preferences> {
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

private class MirrorTokenStore(private var token: String?) : TokenStore {
    override suspend fun get(): String? = token

    override suspend fun put(token: String) {
        this.token = token
    }

    override suspend fun clear() {
        token = null
    }
}
