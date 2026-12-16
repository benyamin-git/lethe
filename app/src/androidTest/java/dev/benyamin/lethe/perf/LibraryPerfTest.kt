package dev.benyamin.lethe.perf

import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.PagingSource
import androidx.room3.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.library.AndroidLibraryStorage
import dev.benyamin.lethe.data.library.FolderIndexer
import dev.benyamin.lethe.data.library.LibraryRepository
import dev.benyamin.lethe.data.library.SongFilter
import dev.benyamin.lethe.data.library.SongSort
import dev.benyamin.lethe.data.search.SearchRepository
import dev.benyamin.lethe.dev.SeedDatabase
import dev.benyamin.lethe.ui.library.LibraryActions
import dev.benyamin.lethe.ui.library.SongsTab
import dev.benyamin.lethe.ui.theme.LetheTheme
import dev.benyamin.lethe.util.Clock
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.runBlocking
import org.junit.AfterClass
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Reference-library performance checks: 10,000 tracks and 5,000 play events
 * seeded once per class. Timings are recorded in docs/performance.md.
 */
@RunWith(AndroidJUnit4::class)
class LibraryPerfTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun warmOpenAndFirstSearchMeetTargets() {
        val started = SystemClock.elapsedRealtime()
        showSongs()
        compose.waitUntil(5_000) { loadedRows() >= PAGE_SIZE }
        val openMs = SystemClock.elapsedRealtime() - started
        assertTrue("warm open took ${openMs}ms", openMs < 1_000)

        val coldSearchMs = measureTimeMillis {
            runBlocking {
                val results = search.searchOnce("glass")
                assertTrue("prefix search returned no songs", results.songs.isNotEmpty())
            }
        }
        val warmSearchMs = (1..5).maxOf {
            measureTimeMillis { runBlocking { search.searchOnce("glass") } }
        }
        Log.i(TAG, "warmOpen=${openMs}ms coldSearch=${coldSearchMs}ms warmSearch=${warmSearchMs}ms")
        assertTrue("first search took ${coldSearchMs}ms", coldSearchMs < 200)
        assertTrue("warm search took ${warmSearchMs}ms", warmSearchMs < 200)
    }

    @Test
    fun pagingLoadsFiveHundredRowsWithinBudget() = runBlocking {
        val source = database.trackDao().pagingSource(
            sort = SongSort.Title.ordinal,
            genre = null,
            format = null,
            availability = null,
        )
        var key: Int? = null
        val times = mutableListOf<Long>()
        repeat(SCROLL_ROWS / PAGE_SIZE) {
            val params: PagingSource.LoadParams<Int> = if (key == null) {
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = PAGE_SIZE,
                    placeholdersEnabled = false,
                )
            } else {
                PagingSource.LoadParams.Append(
                    key = key!!,
                    loadSize = PAGE_SIZE,
                    placeholdersEnabled = false,
                )
            }
            val started = SystemClock.elapsedRealtime()
            val result = source.load(params)
            times += SystemClock.elapsedRealtime() - started
            assertTrue("page ${times.size} failed: $result", result is PagingSource.LoadResult.Page)
            key = (result as PagingSource.LoadResult.Page).nextKey
        }
        val longest = times.max()
        Log.i(TAG, "pages=${times.size} total=${times.sum()}ms longest=${longest}ms each=$times")
        assertTrue("slowest page took ${longest}ms", longest < 200)
    }

    @Test
    fun scrollsThroughFiveHundredRows() {
        showSongs()
        compose.waitUntil(5_000) { loadedRows() >= PAGE_SIZE }
        val started = SystemClock.elapsedRealtime()
        while (loadedRows() < SCROLL_ROWS) {
            val last = loadedRows() - 1
            compose.onNodeWithTag(LIST_TAG).performScrollToIndex(last)
            compose.waitUntil(10_000) { loadedRows() > last }
        }
        val total = SystemClock.elapsedRealtime() - started
        Log.i(TAG, "loadedRows=${loadedRows()} scrollMs=$total")
        assertTrue("loaded ${loadedRows()} rows", loadedRows() >= SCROLL_ROWS)
    }

    private fun showSongs() {
        compose.setContent {
            LetheTheme {
                val items = library.songs(SongSort.Title, SongFilter()).collectAsLazyPagingItems()
                SongsTab(
                    items = items,
                    count = SeedDatabase.TRACK_COUNT,
                    sort = SongSort.Title,
                    filter = SongFilter(),
                    genres = emptyList(),
                    actions = noActions(),
                )
            }
        }
    }

    private fun loadedRows(): Int = compose.onNodeWithTag(LIST_TAG)
        .fetchSemanticsNode()
        .config
        .getOrNull(SemanticsProperties.CollectionInfo)
        ?.rowCount ?: 0

    companion object {
        private const val TAG = "LibraryPerf"
        private const val LIST_TAG = "library-songs"
        private const val PAGE_SIZE = 50
        private const val SCROLL_ROWS = 500

        private lateinit var database: LetheDatabase
        private lateinit var library: LibraryRepository
        private lateinit var search: SearchRepository

        @BeforeClass
        @JvmStatic
        fun seedReferenceLibrary() {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            database = Room.inMemoryDatabaseBuilder(context, LetheDatabase::class.java).build()
            val folderDao = database.folderDao()
            library = LibraryRepository(
                trackDao = database.trackDao(),
                playlistDao = database.playlistDao(),
                folderDao = folderDao,
                storage = AndroidLibraryStorage(context),
                folderIndexer = FolderIndexer(database.trackDao(), folderDao),
                clock = Clock.System,
            )
            search = SearchRepository(database.trackFtsDao(), database.playlistDao())
            runBlocking { SeedDatabase.seed(database) }
            // Manual-only hook for launch/scroll measurements; the file name
            // matches DatabaseModule.DATABASE_NAME.
            if (InstrumentationRegistry.getArguments().getString("seedPersistent") == "true") {
                val persistent = Room.databaseBuilder(context, LetheDatabase::class.java, "lethe.db")
                    .build()
                try {
                    runBlocking { SeedDatabase.seed(persistent) }
                } finally {
                    persistent.close()
                }
            }
        }

        @AfterClass
        @JvmStatic
        fun closeReferenceLibrary() {
            database.close()
        }

        private fun noActions() = LibraryActions(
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
        )
    }
}
