package dev.benyamin.lethe.ui.conflicts

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.SavedStateHandle
import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.ConflictEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.FolderIndexer
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.library.TrackDeletion
import dev.benyamin.lethe.data.sync.Change
import dev.benyamin.lethe.data.sync.ConflictRepository
import dev.benyamin.lethe.data.sync.ConflictResolver
import dev.benyamin.lethe.data.sync.EntityType
import dev.benyamin.lethe.data.sync.HttpSyncApi
import dev.benyamin.lethe.data.sync.Mutation
import dev.benyamin.lethe.data.sync.MirrorTrigger
import dev.benyamin.lethe.data.sync.MutationOp
import dev.benyamin.lethe.data.sync.MutationPusher
import dev.benyamin.lethe.data.sync.MutationResult
import dev.benyamin.lethe.data.sync.MutationStatus
import dev.benyamin.lethe.data.sync.PushOutcome
import dev.benyamin.lethe.data.sync.PushRequest
import dev.benyamin.lethe.data.sync.PushResponse
import dev.benyamin.lethe.data.sync.TrackPayload
import dev.benyamin.lethe.navigation.CONFLICT_ID_ARG
import dev.benyamin.lethe.navigation.LibraryTab
import dev.benyamin.lethe.ui.library.HomeTab
import dev.benyamin.lethe.ui.library.HomeUiState
import dev.benyamin.lethe.ui.library.LibraryActions
import dev.benyamin.lethe.ui.library.LibraryUiState
import dev.benyamin.lethe.ui.theme.LetheTheme
import dev.benyamin.lethe.util.Clock
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConflictInboxTest {

    @get:Rule
    val compose = createComposeRule()

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }
    private val clock = Clock { NOW }
    private val lastPush = AtomicReference<PushRequest?>(null)

    private lateinit var server: MockWebServer
    private lateinit var database: LetheDatabase
    private lateinit var storage: LibraryStorage
    private lateinit var repository: ConflictRepository
    private lateinit var resolver: ConflictResolver

    @Before
    fun setUp() = runBlocking {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.url.encodedPath != "/api/v1/sync/push") {
                    return MockResponse.Builder().code(404).build()
                }
                val body = request.body?.utf8().orEmpty()
                val push = json.decodeFromString<PushRequest>(body)
                lastPush.set(push)
                val response = PushResponse(
                    push.mutations.map { mutation ->
                        MutationResult(
                            mutationId = mutation.mutationId,
                            status = MutationStatus.Applied,
                            revision = 10L,
                        )
                    },
                )
                return MockResponse.Builder()
                    .body(json.encodeToString(response))
                    .build()
            }
        }
        server.start()

        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            LetheDatabase::class.java,
        ).allowMainThreadQueries().build()
        val root = File(
            ApplicationProvider.getApplicationContext<Context>().cacheDir,
            "conflict-inbox",
        ).apply { deleteRecursively(); mkdirs() }
        storage = object : LibraryStorage {
            override val musicDir: File = root
            override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

            override fun fileFor(relativePath: String): File = File(root, relativePath)

            override fun artworkFile(hash: String): File = File(artworkDir, hash)
        }

        repository = ConflictRepository(database.conflictDao(), database.trackDao())
        val api = HttpSyncApi(
            client = OkHttpClient(),
            json = json,
            baseUrl = { server.url("/").toString() },
        )
        resolver = ConflictResolver(
            conflictDao = database.conflictDao(),
            trackDao = database.trackDao(),
            playlistDao = database.playlistDao(),
            pusher = MutationPusher { mutations ->
                PushOutcome.Response(api.push(mutations).results)
            },
            deletion = TrackDeletion(
                trackDao = database.trackDao(),
                playlistDao = database.playlistDao(),
                blobTrashDao = database.blobTrashDao(),
                storage = storage,
                folderIndexer = FolderIndexer(database.trackDao(), database.folderDao()),
                clock = clock,
            ),
            mirror = MirrorTrigger {},
            json = json,
            clock = clock,
        )
    }

    @After
    fun tearDown() {
        database.close()
        server.close()
    }

    @Test
    fun choosingServerArtistPushesOnceAndEmptiesTheInbox() = runBlocking {
        seedTrackConflict()
        compose.setContent { ConflictHost() }

        compose.waitForTag("conflict-row-$CONFLICT_ID")
        compose.onNodeWithTag("conflict-row-$CONFLICT_ID").performClick()

        compose.waitForTag("conflict-server-artist")
        compose.onNodeWithTag("conflict-server-artist").performClick()
        compose.scrollDetailTo("conflict-server-blobHash")
        compose.onNodeWithTag("conflict-server-blobHash").performClick()
        compose.scrollDetailTo("conflict-apply")
        compose.onNodeWithTag("conflict-apply").performClick()

        compose.waitForText("No conflicts")

        val push = lastPush.get()
        assertEquals(1, push?.mutations?.size)
        val mutation = push!!.mutations.single()
        assertEquals(MutationOp.Upsert, mutation.op)
        assertEquals(9L, mutation.baseRevision)
        val payload = json.decodeFromString<TrackPayload>(mutation.payload.toString())
        assertEquals("My Song", payload.title)
        assertEquals("Server Artist", payload.artist)

        val stored = database.trackDao().getAnyById(TRACK_ID)!!
        assertEquals("My Song", stored.title)
        assertEquals("Server Artist", stored.artist)
        assertEquals("blob-server", stored.downloadHash)
        assertEquals("blob-mine", stored.blobHash)
        assertEquals(10L, stored.baseRevision)
        assertEquals(0, repository.observeCount().first())
    }

    @Test
    fun serverDeletionOffersKeepMyEditAndDeletesLocally() = runBlocking {
        seedTrackConflict(serverDeleted = true)
        compose.setContent { ConflictHost() }

        compose.waitForTag("conflict-row-$CONFLICT_ID")
        compose.onNodeWithTag("conflict-row-$CONFLICT_ID").performClick()

        compose.waitForTag("conflict-restore")
        compose.scrollDetailTo("conflict-delete")
        compose.onNodeWithTag("conflict-delete").performClick()

        compose.waitForText("No conflicts")

        assertNull(lastPush.get())
        assertTrue(database.trackDao().getAnyById(TRACK_ID)?.deletedAt != null)
    }

    @Test
    fun homeBannerShowsTheCountAndOpensTheInbox() {
        var opened = false
        compose.setContent {
            LetheTheme {
                HomeTab(
                    state = LibraryUiState(home = HomeUiState(conflictCount = 2)),
                    actions = libraryActions { opened = true },
                )
            }
        }

        compose.onNodeWithTag("conflict-banner").assertExists().performClick()
        assertTrue(opened)
    }

    @Test
    fun homeBannerIsHiddenWhenNothingNeedsReview() {
        compose.setContent {
            LetheTheme {
                HomeTab(
                    state = LibraryUiState(home = HomeUiState(conflictCount = 0)),
                    actions = libraryActions {},
                )
            }
        }

        compose.onNodeWithTag("conflict-banner").assertDoesNotExist()
    }

    private fun libraryActions(openConflicts: () -> Unit) = LibraryActions(
        selectTab = {},
        playSong = { _, _ -> },
        openAlbum = {},
        openArtist = {},
        openGenre = {},
        openPlaylist = {},
        openFolder = {},
        openStats = {},
        openSearch = {},
        openConflicts = openConflicts,
        setSongSort = {},
        setSongFilter = {},
        createPlaylist = { _, _, _ -> },
    )

    @Composable
    private fun ConflictHost() {
        var selectedId by remember { mutableStateOf<String?>(null) }
        LetheTheme {
            if (selectedId == null) {
                val viewModel = remember { ConflictInboxViewModel(repository) }
                val state by viewModel.state.collectAsState()
                ConflictInboxScreen(
                    state = state,
                    actions = ConflictInboxActions(
                        back = {},
                        open = { id -> selectedId = id },
                    ),
                )
            } else {
                key(selectedId) {
                    val viewModel = remember {
                        ConflictDetailViewModel(
                            savedStateHandle = SavedStateHandle(
                                mapOf(CONFLICT_ID_ARG to selectedId),
                            ),
                            repository = repository,
                            resolver = resolver,
                        )
                    }
                    val state by viewModel.state.collectAsState()
                    ConflictDetailScreen(
                        state = state,
                        actions = ConflictDetailActions(
                            back = { selectedId = null },
                            chooseField = viewModel::chooseField,
                            chooseOrder = viewModel::chooseOrder,
                            keepMine = viewModel::keepMine,
                            keepServer = viewModel::keepServer,
                            applyChoices = viewModel::applyChoices,
                            restore = viewModel::restore,
                            deleteEverywhere = viewModel::deleteEverywhere,
                            dismissError = viewModel::dismissError,
                        ),
                    )
                }
            }
        }
    }

    private suspend fun seedTrackConflict(serverDeleted: Boolean = false) {
        database.trackDao().upsert(
            TrackEntity(
                id = TRACK_ID,
                title = "My Song",
                artist = "My Artist",
                album = "Album",
                albumArtist = "My Artist",
                year = 2020,
                trackNo = 1,
                discNo = 1,
                genre = "Rock",
                composer = null,
                comment = null,
                durationMs = 180_000,
                format = "flac",
                sampleRate = 44_100,
                channels = 2,
                bitRate = 900_000,
                relativePath = "Root/mine.flac",
                filePath = "/music/mine.flac",
                fileSize = 1_000,
                blobHash = "blob-mine",
                artworkHash = null,
                importedAt = NOW,
                addedAt = NOW,
                updatedAt = NOW,
                lastPlayedAt = null,
                baseRevision = 2L,
                dirty = true,
                deletedAt = null,
            ),
        )

        val mine = minePayload()
        val serverPayload = mine.copy(
            title = "Server Song",
            artist = "Server Artist",
            blobHash = "blob-server",
        )
        val mutation = Mutation(
            mutationId = "mine-mutation",
            entityType = EntityType.Track,
            entityId = TRACK_ID,
            op = MutationOp.Upsert,
            baseRevision = 2L,
            payload = json.encodeToJsonElement(mine),
        )
        val change = Change(
            entityType = EntityType.Track,
            entityId = TRACK_ID,
            revision = 9L,
            deleted = serverDeleted,
            track = if (serverDeleted) null else serverPayload,
        )
        database.conflictDao().insert(
            ConflictEntity(
                id = CONFLICT_ID,
                entityType = "track",
                entityId = TRACK_ID,
                field = null,
                mineJson = json.encodeToString(mutation),
                serverJson = json.encodeToString(change),
                baseRevision = 2L,
                serverRevision = 9L,
                createdAt = NOW,
            ),
        )
    }

    private fun minePayload() = TrackPayload(
        title = "My Song",
        artist = "My Artist",
        album = "Album",
        albumArtist = "My Artist",
        year = 2020,
        trackNo = 1,
        discNo = 1,
        genre = "Rock",
        composer = null,
        comment = null,
        durationMs = 180_000,
        format = "flac",
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = "Root/mine.flac",
        fileSize = 1_000,
        blobHash = "blob-mine",
        artworkHash = null,
        youtubeId = null,
    )

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.scrollDetailTo(tag: String) {
        onNodeWithTag("conflict-detail-list")
            .performScrollToNode(hasTestTag(tag))
    }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.waitForTag(tag: String) {
        waitUntil(5_000) {
            onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.waitForText(text: String) {
        waitUntil(5_000) {
            onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        const val NOW = 5_000L
        const val CONFLICT_ID = "conflict-1"
        const val TRACK_ID = "track-1"
    }
}
