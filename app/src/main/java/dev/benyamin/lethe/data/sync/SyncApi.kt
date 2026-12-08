package dev.benyamin.lethe.data.sync

import java.io.IOException
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
    suspend fun version(): ServerVersion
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
) : SyncApiFactory, BlobApiFactory {

    override fun create(baseUrl: String): HttpSyncApi = HttpSyncApi(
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
) : SyncApi, BlobApi {

    override suspend fun status(): ServerStatus =
        decode(execute(request(endpoint("api/v1/status")).get().build()))

    override suspend fun version(): ServerVersion =
        decode(execute(request(endpoint("version")).get().build()))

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

    override suspend fun head(hash: String): BlobHead? = withContext(Dispatchers.IO) {
        try {
            client.newCall(request(endpoint(blobPath(hash))).head().build())
                .execute()
                .use { response ->
                    when {
                        response.code == 404 -> null
                        !response.isSuccessful -> throw SyncException(httpError(response.code))
                        else -> BlobHead(
                            response.header("Content-Length")?.toLongOrNull() ?: 0L,
                        )
                    }
                }
        } catch (error: SyncException) {
            throw error
        } catch (error: IOException) {
            throw SyncException(SyncError.Network(error.message ?: "Network error"))
        }
    }

    override suspend fun createUpload(hash: String): UploadSession =
        decode(
            execute(
                request(endpoint(blobPath(hash) + "/uploads"))
                    .post(EMPTY_BODY)
                    .build(),
            ),
        )

    override suspend fun append(
        uploadId: String,
        offset: Long,
        chunk: ByteArray,
    ): AppendOutcome = withContext(Dispatchers.IO) {
        val url = endpoint("api/v1/uploads/$uploadId")
        val request = request(url)
            .header("Upload-Offset", offset.toString())
            .patch(chunk.toRequestBody(BINARY_MEDIA_TYPE))
            .build()
        try {
            client.newCall(request).execute().use { response ->
                if (response.code == 409) {
                    val current = response.header("Upload-Offset")?.toLongOrNull()
                        ?: throw SyncException(
                            SyncError.InvalidResponse(
                                "The server did not report the current upload offset",
                            ),
                        )
                    return@withContext AppendOutcome.OffsetMismatch(current)
                }
                if (!response.isSuccessful) {
                    throw SyncException(httpError(response.code))
                }
                val headerOffset = response.header("Upload-Offset")?.toLongOrNull()
                val bodyOffset = runCatching {
                    json.decodeFromString<AppendResponse>(response.body.string()).offset
                }.getOrNull()
                val next = headerOffset ?: bodyOffset
                    ?: throw SyncException(
                        SyncError.InvalidResponse("The server did not return an upload offset"),
                    )
                AppendOutcome.Appended(next)
            }
        } catch (error: SyncException) {
            throw error
        } catch (error: IOException) {
            throw SyncException(SyncError.Network(error.message ?: "Network error"))
        }
    }

    override suspend fun complete(uploadId: String): UploadedBlob =
        decode(
            execute(
                request(endpoint("api/v1/uploads/$uploadId/complete"))
                    .post(EMPTY_BODY)
                    .build(),
            ),
        )

    override suspend fun download(
        hash: String,
        offset: Long,
        sink: OutputStream,
        onBytes: (Long) -> Unit,
    ): Long = withContext(Dispatchers.IO) {
        val builder = request(endpoint(blobPath(hash))).get()
        if (offset > 0) {
            builder.header("Range", "bytes=$offset-")
        }
        try {
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    throw SyncException(httpError(response.code))
                }
                val source = response.body.source()
                val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                var copied = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = source.read(buffer)
                    if (read == -1) {
                        break
                    }
                    sink.write(buffer, 0, read)
                    copied += read
                    onBytes(copied)
                }
                sink.flush()
                copied
            }
        } catch (error: SyncException) {
            throw error
        } catch (error: IOException) {
            throw SyncException(SyncError.Network(error.message ?: "Network error"))
        }
    }

    private fun blobPath(hash: String): String = "api/v1/blobs/$hash"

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

    @kotlinx.serialization.Serializable
    private data class AppendResponse(val offset: Long)

    private companion object {
        const val DOWNLOAD_BUFFER_BYTES = 64 * 1024

        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val BINARY_MEDIA_TYPE = "application/octet-stream".toMediaType()
        val EMPTY_BODY = ByteArray(0).toRequestBody(BINARY_MEDIA_TYPE)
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
