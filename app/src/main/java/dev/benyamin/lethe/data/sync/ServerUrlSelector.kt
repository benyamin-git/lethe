package dev.benyamin.lethe.data.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.benyamin.lethe.data.settings.safeData
import dev.benyamin.lethe.di.SyncDataStore
import dev.benyamin.lethe.util.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Chooses the server URL for the next request. Configured order is priority
 * order: the selector sticks to the last URL that worked and retests a
 * higher-priority URL at most every fifteen minutes.
 */
@Singleton
class ServerUrlSelector @Inject constructor(
    private val repository: ServerConfigRepository,
    @param:SyncDataStore private val dataStore: DataStore<Preferences>,
    private val clock: Clock,
) {

    val lastWorking: Flow<String?> = dataStore.safeData()
        .map { preferences -> preferences[LAST_WORKING] }

    /** The URL to try first, or null when no server is configured. */
    suspend fun current(): String? {
        val urls = repository.config.first()?.urls.orEmpty()
        if (urls.isEmpty()) {
            return null
        }

        val preferences = dataStore.safeData().first()
        val sticky = preferences[LAST_WORKING]?.takeIf { url -> url in urls }
            ?: return urls.first()
        val stickyIndex = urls.indexOf(sticky)
        val lastRetest = preferences[LAST_RETEST_AT] ?: 0L
        val retestDue = clock.now() - lastRetest >= RETEST_INTERVAL_MS
        return if (stickyIndex > 0 && retestDue) urls.first() else sticky
    }

    /**
     * Picks the next URL after [failed]. The sticky URL is preferred, then the
     * remaining configured URLs in priority order. Each URL is tried at most
     * once per sync.
     */
    suspend fun next(failed: String, attempted: Set<String>): String? {
        val urls = repository.config.first()?.urls.orEmpty()
        val sticky = dataStore.safeData().first()[LAST_WORKING]
        if (sticky != null && sticky in urls && sticky != failed && sticky !in attempted) {
            return sticky
        }
        return urls.firstOrNull { url -> url != failed && url !in attempted }
    }

    suspend fun markSuccess(url: String) {
        dataStore.edit { preferences ->
            preferences[LAST_WORKING] = url
            preferences[LAST_RETEST_AT] = clock.now()
        }
    }

    /**
     * Records a failed attempt. The sticky URL is kept so the next sync starts
     * from it, and the retest clock is reset so a higher-priority probe is not
     * repeated immediately.
     */
    @Suppress("UNUSED_PARAMETER")
    suspend fun markFailure(url: String) {
        dataStore.edit { preferences ->
            preferences[LAST_RETEST_AT] = clock.now()
        }
    }

    companion object {
        const val RETEST_INTERVAL_MS = 15 * 60 * 1000L

        private val LAST_WORKING = stringPreferencesKey("last_working_url")
        private val LAST_RETEST_AT = longPreferencesKey("last_retest_at")
    }
}
