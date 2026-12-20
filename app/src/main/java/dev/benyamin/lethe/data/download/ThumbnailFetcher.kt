package dev.benyamin.lethe.data.download

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import dev.benyamin.lethe.data.tags.MAX_ARTWORK_BYTES
import dev.benyamin.lethe.data.tags.validateArtwork
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

interface ThumbnailFetcher {
    suspend fun fetch(url: String): ByteArray?
}

@Singleton
class OkHttpThumbnailFetcher @Inject constructor() : ThumbnailFetcher {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .build()

    override suspend fun fetch(url: String): ByteArray? = withContext(Dispatchers.IO) {
        if (!url.startsWith("https://")) {
            return@withContext null
        }
        try {
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext null
                }
                val body = response.body ?: return@withContext null
                if (body.contentLength() > MAX_ARTWORK_BYTES) {
                    return@withContext null
                }
                val bytes = body.byteStream().use { input ->
                    readLimited(input, MAX_ARTWORK_BYTES)
                } ?: return@withContext null
                if (validateArtwork(bytes).isSuccess) {
                    return@withContext bytes
                }
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: return@withContext null
                try {
                    val output = ByteArrayOutputStream()
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)) {
                        return@withContext null
                    }
                    val jpeg = output.toByteArray()
                    if (jpeg.size > MAX_ARTWORK_BYTES || validateArtwork(jpeg).isFailure) {
                        null
                    } else {
                        jpeg
                    }
                } finally {
                    bitmap.recycle()
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readLimited(input: InputStream, maxBytes: Int): ByteArray? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) {
                break
            }
            total += read
            if (total > maxBytes) {
                return null
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }
}
