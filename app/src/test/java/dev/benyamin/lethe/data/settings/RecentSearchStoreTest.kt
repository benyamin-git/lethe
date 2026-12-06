package dev.benyamin.lethe.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentSearchStoreTest {

    @Test
    fun newSearchGoesFirstAndDropsCaseInsensitiveDuplicates() {
        val updated = addRecentSearch(
            existing = listOf("Rock", "jazz", "ambient"),
            query = "rock",
        )

        assertEquals(listOf("rock", "jazz", "ambient"), updated)
    }

    @Test
    fun listIsCappedAtTenNewestSearches() {
        val existing = (1..10).map { index -> "query $index" }

        val updated = addRecentSearch(existing = existing, query = "newest")

        assertEquals(10, updated.size)
        assertEquals("newest", updated.first())
        assertEquals("query 9", updated.last())
    }

    @Test
    fun blankQueriesAreIgnoredAndWhitespaceIsNormalized() {
        assertEquals(listOf("a", "b"), addRecentSearch(listOf("a", "b"), "   "))
        assertEquals("ambient drone", normalizedSearchQuery("  ambient \n drone  "))
    }

    @Test
    fun decodingDropsBlanksAndDuplicates() {
        assertEquals(
            listOf("rock", "jazz"),
            decodeRecentSearches("rock\n\njazz\n rock \n"),
        )
        assertEquals(emptyList<String>(), decodeRecentSearches(null))
    }
}
