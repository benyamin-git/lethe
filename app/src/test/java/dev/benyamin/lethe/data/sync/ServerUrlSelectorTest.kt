package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.util.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class ServerUrlSelectorTest {

    private var now = 0L
    private val clock = Clock { now }
    private val dataStore = InMemoryPreferencesDataStore()
    private val configs = ServerConfigRepository(
        dataStore = dataStore,
        tokenStore = MemoryTokenStore("token"),
        client = OkHttpClient(),
        json = Json { ignoreUnknownKeys = true; explicitNulls = false },
    )
    private val selector = ServerUrlSelector(configs, dataStore, clock)

    private val firstUrl = "https://one.example"
    private val secondUrl = "https://two.example"

    @Before
    fun setUp() = runBlocking {
        configs.save(
            ServerConfig("server-1", "Home", listOf(firstUrl, secondUrl), "Pixel"),
            "token",
        )
    }

    @Test
    fun sticksToTheLastWorkingUrlAndRetestsHigherPriorityAfterTheInterval() = runBlocking {
        assertEquals(firstUrl, selector.current())

        selector.markSuccess(secondUrl)

        assertEquals(secondUrl, selector.current())
        assertEquals(secondUrl, selector.lastWorking.first())

        now += ServerUrlSelector.RETEST_INTERVAL_MS - 1
        assertEquals(secondUrl, selector.current())

        now += 2
        assertEquals(firstUrl, selector.current())
    }

    @Test
    fun failureKeepsTheStickyUrlAndNextReturnsTheFallback() = runBlocking {
        selector.markSuccess(secondUrl)
        selector.markFailure(firstUrl)

        assertEquals(secondUrl, selector.current())
        assertEquals(firstUrl, selector.next(failed = secondUrl, attempted = setOf(secondUrl)))
        assertNull(selector.next(failed = firstUrl, attempted = setOf(firstUrl, secondUrl)))
    }

    @Test
    fun aRemovedUrlFallsBackToTheFirstConfiguredUrl() = runBlocking {
        selector.markSuccess(secondUrl)

        configs.save(
            ServerConfig("server-1", "Home", listOf(firstUrl), "Pixel"),
            "token",
        )

        assertEquals(firstUrl, selector.current())
    }

    @Test
    fun noConfiguredServerReturnsNull() = runBlocking {
        val emptyStore = InMemoryPreferencesDataStore()
        val empty = ServerUrlSelector(
            ServerConfigRepository(
                dataStore = emptyStore,
                tokenStore = MemoryTokenStore(),
                client = OkHttpClient(),
                json = Json { ignoreUnknownKeys = true },
            ),
            emptyStore,
            clock,
        )

        assertNull(empty.current())
    }
}
