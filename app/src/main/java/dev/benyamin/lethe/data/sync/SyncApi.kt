package dev.benyamin.lethe.data.sync

import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

interface SyncApi {
    suspend fun status(): ServerStatus
    suspend fun pull(cursor: Long, limit: Int): PullResponse
    suspend fun push(mutations: List<Mutation>): PushResponse
}

/**
 * Creates a client bound to one explicit base URL, so a failover attempt never
 * silently switches hosts halfway through a sync.
 */
fun interface SyncApiFactory {
    fun create(baseUrl: String): SyncApi
}

@Singleton
class HttpSyncApiFactory @Inject constructor(
    private val client: OkHttpClient,
    private val json: Json,
) : SyncApiFactory {

    override fun create(baseUrl: String): SyncApi = HttpSyncApi(
        client = client,
        json = json,
        baseUrl = { baseUrl },
    )
}

/**
 * Small REST client for the Lethe sync server. The base URL is looked up per
 * call so the engine can fail over between configured URLs.
 */
class HttpSyncApi(
    private val client: OkHttpClient,
    private val json: Json,
    private val baseUrl: suspend () -> String?,
    private val accessToken: String? = null,
) : SyncApi {

    override suspend fun status(): ServerStatus =
        decode(execute(request(endpoint("api/v1/status")).get().build()))

    override suspend fun pull(cursor: Long, limit: Int): PullResponse {
        val url = endpoint("api/v1/sync").newBuilder()
            .addQueryParameter("cursor", cursor.toString())
            .addQueryParameter("limit", limit.toString())
            .build()
        return decode(execute(request(url).get().build()))
    }

    override suspend fun push(mutations: List<Mutation>): PushResponse {
        val body = json.encodeToString(PushRequest(mutations))
            .toRequestBody(JSON_MEDIA_TYPE)
        return decode(execute(request(endpoint("api/v1/sync/push")).post(body).build()))
    }

    private suspend fun endpoint(path: String): HttpUrl {
        val base = baseUrl()?.toHttpUrlOrNull() ?: throw SyncException(SyncError.Offline)
        return base.newBuilder().addPathSegments(path).build()
    }

    private fun request(url: HttpUrl): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
        accessToken?.let { builder.header("Authorization", "Bearer $it") }
        return builder
    }

    private suspend fun execute(request: Request): String = withContext(Dispatchers.IO) {
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw SyncException(httpError(response.code))
                }
                response.body.string()
            }
        } catch (error: SyncException) {
            throw error
        } catch (error: IOException) {
            throw SyncException(SyncError.Network(error.message ?: "Network error"))
        }
    }

    private inline fun <reified T> decode(body: String): T = try {
        json.decodeFromString<T>(body)
    } catch (error: SerializationException) {
        throw SyncException(SyncError.InvalidResponse(error.message ?: "Invalid response"))
    } catch (error: IllegalArgumentException) {
        throw SyncException(SyncError.InvalidResponse(error.message ?: "Invalid response"))
    }

    private fun httpError(code: Int): SyncError =
        if (code == 401) SyncError.TokenRevoked else SyncError.Http(code)

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

/** Adds the cached device token unless the request already sets its own. */
class AuthInterceptor(
    private val tokenStore: KeystoreTokenStore,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.header("Authorization") != null) {
            return chain.proceed(request)
        }
        // OkHttp interceptors are synchronous; the token itself is cached after
        // the first read, so this does not touch the keystore per request.
        val token = runBlocking { tokenStore.get() }
        val authorized = if (token == null) {
            request
        } else {
            request.newBuilder().header("Authorization", "Bearer $token").build()
        }
        return chain.proceed(authorized)
    }
}
