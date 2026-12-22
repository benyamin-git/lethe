package dev.benyamin.lethe.ui

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.dao.ConflictDao
import dev.benyamin.lethe.data.db.dao.SyncStateDao
import dev.benyamin.lethe.data.db.entity.ConflictEntity
import dev.benyamin.lethe.data.db.entity.SyncStateEntity
import dev.benyamin.lethe.data.library.ExclusionRepository
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.sync.BlobDownloader
import dev.benyamin.lethe.data.sync.BlobUploader
import dev.benyamin.lethe.data.sync.ConflictRepository
import dev.benyamin.lethe.data.sync.DownloadQueue
import dev.benyamin.lethe.data.sync.FreeSpace
import dev.benyamin.lethe.data.sync.HttpSyncApiFactory
import dev.benyamin.lethe.data.sync.MirrorGate
import dev.benyamin.lethe.data.sync.MirrorManager
import dev.benyamin.lethe.data.sync.MirrorTrigger
import dev.benyamin.lethe.data.sync.PendingSyncChanges
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import dev.benyamin.lethe.data.sync.ServerUrlSelector
import dev.benyamin.lethe.data.sync.StoragePreflight
import dev.benyamin.lethe.data.sync.SyncProgressStore
import dev.benyamin.lethe.data.sync.SyncStateRepository
import dev.benyamin.lethe.data.sync.SyncTrigger
import dev.benyamin.lethe.data.sync.TokenStore
import dev.benyamin.lethe.data.sync.TransferResult
import dev.benyamin.lethe.data.sync.UploadQueue
import dev.benyamin.lethe.data.settings.TransferBlock
import dev.benyamin.lethe.ui.sync.SyncSetupActions
import dev.benyamin.lethe.ui.sync.SyncSetupError
import dev.benyamin.lethe.ui.sync.SyncSetupScreen
import dev.benyamin.lethe.ui.sync.SyncSetupUiState
import dev.benyamin.lethe.ui.sync.SyncViewModel
import dev.benyamin.lethe.ui.theme.LetheTheme
import dev.benyamin.lethe.util.Clock
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SyncSetupTest {

    @get:Rule
    val compose = createComposeRule()

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private lateinit var server: MockWebServer
    private lateinit var dataStore: TestPreferencesDataStore
    private lateinit var tokens: TestTokenStore
    private lateinit var repository: ServerConfigRepository
    private lateinit var database: LetheDatabase
    private lateinit var viewModel: SyncViewModel

    @Before
    fun setUp() {
        // Android 17 gates local-network sockets. The screen requests the
        // permission before Test and Save, and a Compose test cannot answer the
        // system dialog, so grant it up front.
        grantLocalNetworkAccess()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                return if (path.endsWith("/api/v1/status")) {
                    MockResponse.Builder()
                        .body(
                            """
                            {"tracks":12,"playlists":3,"play_events":40,"devices":2,
                             "storage_used_bytes":1048576,"quota_bytes":1073741824,
                             "revision":7}
                            """.trimIndent(),
                        )
                        .build()
                } else {
                    MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()

        dataStore = TestPreferencesDataStore()
        tokens = TestTokenStore()
        repository = ServerConfigRepository(
            dataStore = dataStore,
            tokenStore = tokens,
            client = OkHttpClient(),
            json = json,
        )
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, LetheDatabase::class.java).build()
        val storage = SyncTestStorage(
            File(context.cacheDir, "sync-setup-test").apply { deleteRecursively() },
        )
        val trackDao = database.trackDao()
        val mirror = MirrorManager(
            trackDao = trackDao,
            exclusionDao = database.exclusionDao(),
            storage = storage,
            preflight = StoragePreflight(FreeSpace { 1_000_000_000L }),
            downloadQueue = DownloadQueue(
                BlobDownloader { hash, _, _ -> TransferResult.Success(hash, 0) },
            ),
            gate = MirrorGate { false },
        )
        val uploads = UploadQueue(
            trackDao = trackDao,
            exclusionDao = database.exclusionDao(),
            storage = storage,
            uploader = BlobUploader { hash, _, _ -> TransferResult.Success(hash, 0) },
        )
        val clock = Clock { 1_700_000_000_000L }
        val mirrorTrigger = MirrorTrigger {}
        viewModel = SyncViewModel(
            configRepository = repository,
            tokenStore = tokens,
            selector = ServerUrlSelector(repository, dataStore, clock),
            apiFactory = HttpSyncApiFactory(OkHttpClient(), json),
            syncState = SyncStateRepository(TestSyncStateDao(), clock),
            conflictRepository = ConflictRepository(TestConflictDao(), trackDao),
            progressStore = SyncProgressStore(dataStore, json, clock),
            pendingChanges = PendingSyncChanges { flowOf(0) },
            syncTrigger = SyncTrigger { _ -> },
            mirrorTrigger = mirrorTrigger,
            trackDao = trackDao,
            exclusionDao = database.exclusionDao(),
            exclusionRepository = ExclusionRepository(
                trackDao = trackDao,
                exclusionDao = database.exclusionDao(),
                storage = storage,
                mirror = mirrorTrigger,
                clock = clock,
            ),
            mirrorManager = mirror,
            uploadQueue = uploads,
        )
    }

    @After
    fun tearDown() {
        server.close()
        database.close()
    }

    private fun grantLocalNetworkAccess() {
        if (Build.VERSION.SDK_INT < 37) return
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.grantRuntimePermission(
            instrumentation.targetContext.packageName,
            Manifest.permission.ACCESS_LOCAL_NETWORK,
        )
    }

    @Test
    fun addsReordersTestsAndSavesWithOneHttpConfirmation() {
        compose.setContent {
            LetheTheme {
                val state by viewModel.state.collectAsState()
                SyncSetupScreen(
                    state = state,
                    actions = SyncSetupActions(
                        back = {},
                        setServerName = viewModel::setServerName,
                        setDeviceName = viewModel::setDeviceName,
                        setToken = viewModel::setToken,
                        addUrl = viewModel::addUrl,
                        removeUrl = viewModel::removeUrl,
                        moveUrlUp = viewModel::moveUrlUp,
                        moveUrlDown = viewModel::moveUrlDown,
                        testConnection = viewModel::testConnection,
                        save = viewModel::save,
                        confirmInsecureHttp = viewModel::confirmInsecureHttp,
                        dismissInsecureHttp = viewModel::dismissInsecureHttp,
                        syncNow = viewModel::syncNow,
                    ),
                )
            }
        }

        val first = server.url("/").toString().trimEnd('/')
        val second = server.url("/lethe/").toString().trimEnd('/')

        addUrl(first)
        addUrl(second)
        assertEquals(listOf(first, second), viewModel.state.value.urls.map { it.url })

        scrollTo("sync-token-action")
        compose.onNodeWithTag("sync-token-action").performClick()
        compose.onNodeWithTag("sync-token-field").performTextInput("test-token")
        compose.onNodeWithTag("sync-token-confirm").performClick()
        compose.waitForIdle()

        scrollTo("sync-test-connection")
        compose.onNodeWithTag("sync-test-connection").performClick()
        compose.waitUntil(10_000) { viewModel.state.value.status?.online == true }
        compose.waitForIdle()

        scrollTo("sync-url-more-1")
        compose.onNodeWithTag("sync-url-more-1").performClick()
        compose.onNodeWithTag("sync-url-move-up-1").performClick()
        compose.waitForIdle()
        assertEquals(listOf(second, first), viewModel.state.value.urls.map { it.url })

        scrollTo("sync-save")
        compose.onNodeWithTag("sync-save").performClick()
        compose.waitUntil(5_000) { viewModel.state.value.pendingInsecureHttp }
        compose.onNodeWithTag("sync-http-dialog").assertExists()
        compose.onNodeWithTag("sync-http-confirm").performClick()
        compose.waitUntil(10_000) { viewModel.state.value.configured }

        val saved = runBlocking { repository.config.first() }!!
        assertEquals(listOf(second, first), saved.urls)
        assertEquals("Lethe", saved.name)
        assertEquals("test-token", tokens.token)
        assertEquals(true, runBlocking { repository.insecureHttpAcknowledged.first() })

        compose.waitUntil(10_000) { viewModel.state.value.status?.online == true }
        scrollTo("sync-insecure-chip")
        compose.onNodeWithTag("sync-insecure-chip").assertExists()
        scrollTo("sync-status-card")
        compose.onNodeWithText("1.0 MB / 1.0 GB").assertExists()
        compose.onNodeWithText("Online").assertExists()

        scrollTo("sync-save")
        compose.onNodeWithTag("sync-save").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("sync-http-dialog").assertDoesNotExist()
    }

    @Test
    fun blockedTransfersExplainThatAudioIsWaitingForWiFi() {
        compose.setContent {
            LetheTheme {
                SyncSetupScreen(
                    state = SyncSetupUiState(
                        configured = true,
                        error = SyncSetupError.TransfersBlocked(TransferBlock.Metered),
                    ),
                    actions = SyncSetupActions(
                        back = {},
                        setServerName = {},
                        setDeviceName = {},
                        setToken = {},
                        addUrl = {},
                        removeUrl = {},
                        moveUrlUp = {},
                        moveUrlDown = {},
                        testConnection = {},
                        save = {},
                        confirmInsecureHttp = {},
                        dismissInsecureHttp = {},
                        syncNow = {},
                    ),
                )
            }
        }

        compose.onNodeWithTag("sync-screen")
            .performScrollToNode(hasTestTag("sync-error"))
        compose.onNodeWithText(
            "Audio transfers are paused: waiting for Wi-Fi. " +
                "Allow mobile data in Settings → Network.",
        ).assertExists()
    }

    private fun addUrl(url: String) {
        scrollTo("sync-add-url")
        compose.onNodeWithTag("sync-add-url").performClick()
        compose.onNodeWithTag("sync-url-field").performTextInput(url)
        compose.onNodeWithTag("sync-url-add").performClick()
        compose.waitForIdle()
    }

    private fun scrollTo(tag: String) {
        compose.onNodeWithTag("sync-screen").performScrollToNode(hasTestTag(tag))
    }
}

private class TestPreferencesDataStore : DataStore<Preferences> {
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

private class TestTokenStore(var token: String? = null) : TokenStore {
    override suspend fun get(): String? = token

    override suspend fun put(token: String) {
        this.token = token
    }

    override suspend fun clear() {
        token = null
    }
}

private class SyncTestStorage(root: File) : LibraryStorage {
    override val musicDir: File = File(root, "music").apply { mkdirs() }
    override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

    override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

    override fun artworkFile(hash: String): File = File(artworkDir, hash)
}

private class TestSyncStateDao : SyncStateDao {
    private var state: SyncStateEntity? = null

    override fun get(): Flow<SyncStateEntity?> = MutableStateFlow(state)

    override suspend fun getNow(): SyncStateEntity? = state

    override suspend fun upsert(state: SyncStateEntity) {
        this.state = state
    }
}

private class TestConflictDao : ConflictDao {
    private val count = MutableStateFlow(0)

    override fun observeCount(): Flow<Int> = count

    override fun observeAll(): Flow<List<ConflictEntity>> = MutableStateFlow(emptyList())

    override suspend fun getAll(): List<ConflictEntity> = emptyList()

    override suspend fun get(id: String): ConflictEntity? = null

    override fun observeById(id: String): Flow<ConflictEntity?> = MutableStateFlow(null)

    override suspend fun insert(conflict: ConflictEntity) = Unit

    override suspend fun exists(
        entityType: String,
        entityId: String,
        serverRevision: Long,
    ): Boolean = false

    override suspend fun conflictedKeys(): List<String> = emptyList()

    override suspend fun delete(id: String) = Unit

    override suspend fun deleteForEntity(entityType: String, entityId: String) = Unit

    override suspend fun deleteAll() = Unit
}
