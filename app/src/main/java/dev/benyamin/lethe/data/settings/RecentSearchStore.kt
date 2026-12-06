package dev.benyamin.lethe.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Keeps the last ten submitted searches in the shared settings DataStore.
 * Newest first, case-insensitive duplicates collapse onto the newest spelling.
 */
@Singleton
class RecentSearchStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {

    val recent: Flow<List<String>> = dataStore.safeData().map { preferences ->
        decodeRecentSearches(preferences[RECENT])
    }

    suspend fun record(query: String) {
        val normalized = normalizedSearchQuery(query)
        if (normalized.isEmpty()) {
            return
        }
        dataStore.edit { preferences ->
            preferences[RECENT] = addRecentSearch(
                existing = decodeRecentSearches(preferences[RECENT]),
                query = normalized,
            ).joinToString(SEPARATOR)
        }
    }

    suspend fun clear() {
        dataStore.edit { preferences -> preferences.remove(RECENT) }
    }

    private companion object {
        const val SEPARATOR = "\n"
        val RECENT = stringPreferencesKey("recent_searches")
    }
}

const val RECENT_SEARCH_LIMIT = 10

internal fun normalizedSearchQuery(raw: String): String =
    raw.replace(Regex("\\s+"), " ").trim()

/** Adds [query] at the front, removes duplicates and caps the list. */
internal fun addRecentSearch(
    existing: List<String>,
    query: String,
    limit: Int = RECENT_SEARCH_LIMIT,
): List<String> {
    val normalized = normalizedSearchQuery(query)
    if (normalized.isEmpty()) {
        return existing.take(limit)
    }
    return (listOf(normalized) + existing.filterNot { saved ->
        saved.equals(normalized, ignoreCase = true)
    }).take(limit)
}

internal fun decodeRecentSearches(raw: String?): List<String> = raw
    ?.split('\n')
    ?.map { value -> normalizedSearchQuery(value) }
    ?.filter { value -> value.isNotEmpty() }
    ?.distinct()
    ?.take(RECENT_SEARCH_LIMIT)
    .orEmpty()
