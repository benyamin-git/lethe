package dev.benyamin.lethe.data.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.benyamin.lethe.data.settings.safeData
import dev.benyamin.lethe.di.SyncDataStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient

@Singleton
class ServerConfigRepository @Inject constructor(
    @param:SyncDataStore private val dataStore: DataStore<Preferences>,
    private val tokenStore: TokenStore,
    private val client: OkHttpClient,
    private val json: Json,
) {

    val config: Flow<ServerConfig?> = dataStore.safeData().map { preferences ->
        preferences[CONFIG]?.let { raw ->
            runCatching { json.decodeFromString<ServerConfig>(raw) }.getOrNull()
        }
    }

    suspend fun save(config: ServerConfig, token: String) {
        val normalized = config.copy(
            urls = config.urls.mapNotNull(::normalizeServerUrl).distinct(),
        )
        if (token.isNotBlank()) {
            tokenStore.put(token.trim())
        }
        dataStore.edit { preferences ->
            preferences[CONFIG] = json.encodeToString(normalized)
        }
    }

    suspend fun test(url: String, token: String): TestResult {
        val normalized = normalizeServerUrl(url)
            ?: return TestResult.Failure(
                SyncError.Network("Enter a valid http(s) server URL"),
            )
        val api = HttpSyncApi(client, json, { normalized }, token.trim())
        return try {
            TestResult.Success(api.status())
        } catch (error: SyncException) {
            TestResult.Failure(error.error)
        }
    }

    private companion object {
        val CONFIG = stringPreferencesKey("server_config")
    }
}

/**
 * Trims whitespace and trailing slashes, keeps an optional path prefix, and
 * rejects URLs that would leak credentials or carry a query or fragment.
 */
internal fun normalizeServerUrl(raw: String): String? {
    val url = raw.trim().toHttpUrlOrNull() ?: return null
    if (url.scheme != "http" && url.scheme != "https") return null
    if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
    if (url.query != null || url.fragment != null) return null

    val path = url.encodedPath.trimEnd('/').ifEmpty { "/" }
    return url.newBuilder()
        .encodedPath(path)
        .build()
        .toString()
        .trimEnd('/')
}
