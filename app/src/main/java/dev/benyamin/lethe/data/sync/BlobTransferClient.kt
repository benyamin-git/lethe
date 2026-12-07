package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.util.sha256
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first

/**
 * Resumable content-addressed transfers. Uploads resume from the offset the
 * server reports, downloads resume from a `.part` file, and both verify the
 * SHA-256 before the bytes become visible. Failures map to the same [SyncError]
 * values as metadata sync so callers can decide whether to retry.
 */
@Singleton
class BlobTransferClient @Inject constructor(
    private val apiFactory: BlobApiFactory,
    private val selector: ServerUrlSelector,
    private val configRepository: ServerConfigRepository,
    private val tokenStore: TokenStore,
    private val syncState: SyncStateRepository,
) {

    suspend fun upload(
        hash: String,
        file: File,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): TransferResult {
        val invalid = validate(hash, file)
        if (invalid != null) {
            return TransferResult.Failure(hash, invalid)
        }
        val total = file.length()
        return withApi(hash) { api ->
            try {
                uploadOn(api, hash, file, total, onProgress)
            } catch (error: IOException) {
                TransferResult.Failure(
                    hash,
                    SyncError.Network(error.message ?: "Could not read the local file"),
                )
            }
        }
    }

    suspend fun download(
        hash: String,
        destination: File,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): TransferResult {
        if (!HASH_PATTERN.matches(hash)) {
            return TransferResult.Failure(
                hash,
                SyncError.InvalidResponse("Blob hash must be 64 lowercase hex characters"),
            )
        }
        if (destination.isFile && runCatching { sha256(destination) }.getOrNull() == hash) {
            return TransferResult.Success(hash, destination.length())
        }
        return withApi(hash) { api ->
            var lastError: SyncError? = null
            repeat(DOWNLOAD_ATTEMPTS) {
                try {
                    val size = downloadOn(api, hash, destination, onProgress)
                    return@withApi TransferResult.Success(hash, size)
                } catch (error: SyncException) {
                    val reason = error.error
                    if (reason is SyncError.Network || reason is SyncError.InvalidResponse) {
                        lastError = reason
                    } else if (reason is SyncError.Http && reason.code == 416) {
                        partFile(destination).delete()
                        lastError = reason
                    } else {
                        throw error
                    }
                } catch (error: IOException) {
                    lastError = SyncError.Network(
                        error.message ?: "Could not write the local file",
                    )
                }
            }
            val error = lastError ?: SyncError.InvalidResponse("Download failed")
            if (error is SyncError.Network) {
                throw SyncException(error)
            }
            TransferResult.Failure(hash, error)
        }
    }

    private suspend fun uploadOn(
        api: BlobApi,
        hash: String,
        file: File,
        size: Long,
        onProgress: (Long, Long) -> Unit,
    ): TransferResult {
        api.head(hash)?.let { existing ->
            return if (existing.size == size) {
                onProgress(size, size)
                TransferResult.Success(hash, size)
            } else {
                TransferResult.Failure(
                    hash,
                    SyncError.InvalidResponse(
                        "The server already stores a different size for this blob",
                    ),
                )
            }
        }

        val session = api.createUpload(hash)
        if (session.alreadyExists) {
            return if (session.offset == size) {
                onProgress(size, size)
                TransferResult.Success(hash, size)
            } else {
                TransferResult.Failure(
                    hash,
                    SyncError.InvalidResponse(
                        "The server already stores a different size for this blob",
                    ),
                )
            }
        }
        val uploadId = session.uploadId
            ?: return TransferResult.Failure(
                hash,
                SyncError.InvalidResponse("The server did not return an upload session"),
            )

        var offset = session.offset
        if (offset < 0 || offset > size) {
            return TransferResult.Failure(
                hash,
                SyncError.InvalidResponse("The server returned an invalid upload offset"),
            )
        }
        if (offset > 0) {
            onProgress(offset, size)
        }

        RandomAccessFile(file, "r").use { source ->
            source.seek(offset)
            var corrections = 0
            while (offset < size) {
                currentCoroutineContext().ensureActive()
                val length = min(CHUNK_BYTES.toLong(), size - offset).toInt()
                val chunk = ByteArray(length)
                source.readFully(chunk)
                when (val outcome = api.append(uploadId, offset, chunk)) {
                    is AppendOutcome.Appended -> {
                        offset = outcome.offset
                        onProgress(offset, size)
                        if (offset < 0 || offset > size) {
                            return TransferResult.Failure(
                                hash,
                                SyncError.InvalidResponse(
                                    "The server returned an invalid upload offset",
                                ),
                            )
                        }
                        source.seek(offset)
                    }
                    is AppendOutcome.OffsetMismatch -> {
                        if (outcome.offset < 0 || outcome.offset > size) {
                            return TransferResult.Failure(
                                hash,
                                SyncError.InvalidResponse(
                                    "The server returned an invalid upload offset",
                                ),
                            )
                        }
                        offset = outcome.offset
                        source.seek(offset)
                        corrections++
                        if (corrections > MAX_OFFSET_CORRECTIONS) {
                            return TransferResult.Failure(
                                hash,
                                SyncError.InvalidResponse("The upload offset kept changing"),
                            )
                        }
                    }
                }
            }
        }

        val completed = api.complete(uploadId)
        if (completed.hash != hash || completed.size != size) {
            return TransferResult.Failure(
                hash,
                SyncError.InvalidResponse("The server stored different bytes than were uploaded"),
            )
        }
        return TransferResult.Success(hash, size)
    }

    private suspend fun downloadOn(
        api: BlobApi,
        hash: String,
        destination: File,
        onProgress: (Long, Long) -> Unit,
    ): Long {
        val size = api.head(hash)?.size
            ?: throw SyncException(SyncError.Http(404))
        destination.parentFile?.mkdirs()
        val part = partFile(destination)
        var offset = part.length()
        if (offset > size) {
            part.delete()
            offset = 0
        }
        if (offset == size && size > 0) {
            if (sha256(part) == hash) {
                publish(part, destination)
                onProgress(size, size)
                return size
            }
            part.delete()
            offset = 0
        }

        FileOutputStream(part, true).use { sink ->
            if (offset > 0) {
                onProgress(offset, size)
            }
            api.download(hash, offset, sink) { copied ->
                onProgress(offset + copied, size)
            }
        }

        if (part.length() != size) {
            throw SyncException(
                SyncError.InvalidResponse("The server sent an incomplete blob"),
            )
        }
        val actual = sha256(part)
        if (actual != hash) {
            part.delete()
            throw SyncException(
                SyncError.InvalidResponse("The downloaded bytes do not match the blob hash"),
            )
        }
        publish(part, destination)
        onProgress(size, size)
        return size
    }

    private suspend fun withApi(
        hash: String,
        block: suspend (BlobApi) -> TransferResult,
    ): TransferResult {
        if (configRepository.config.first() == null) {
            return TransferResult.Failure(hash, SyncError.Offline)
        }
        if (tokenStore.get() == null || configRepository.authRevoked.first()) {
            configRepository.markAuthRevoked()
            return TransferResult.Failure(hash, SyncError.TokenRevoked)
        }

        var url = selector.current()
        val attempted = mutableSetOf<String>()
        while (url != null && attempted.add(url)) {
            try {
                val result = block(apiFactory.create(url))
                if (result is TransferResult.Success) {
                    selector.markSuccess(url)
                }
                return result
            } catch (error: SyncException) {
                when (val reason = error.error) {
                    is SyncError.Network, SyncError.Offline -> {
                        selector.markFailure(url)
                        url = selector.next(url, attempted)
                    }
                    else -> {
                        if (reason == SyncError.TokenRevoked) {
                            configRepository.markAuthRevoked()
                        } else {
                            syncState.setError(reason.toString())
                        }
                        return TransferResult.Failure(hash, reason)
                    }
                }
            }
        }
        return TransferResult.Failure(hash, SyncError.Offline)
    }

    private fun validate(hash: String, file: File): SyncError? {
        if (!HASH_PATTERN.matches(hash)) {
            return SyncError.InvalidResponse("Blob hash must be 64 lowercase hex characters")
        }
        if (!file.isFile) {
            return SyncError.InvalidResponse("The local file does not exist")
        }
        val actual = runCatching { sha256(file) }.getOrNull()
            ?: return SyncError.InvalidResponse("Could not read the local file")
        return if (actual == hash) {
            null
        } else {
            SyncError.InvalidResponse("The local file does not match the blob hash")
        }
    }

    private fun publish(part: File, destination: File) {
        try {
            Files.move(
                part.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (error: AtomicMoveNotSupportedException) {
            Files.move(
                part.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    private fun partFile(destination: File): File =
        File(destination.absolutePath + ".part")

    private companion object {
        const val CHUNK_BYTES = 8 * 1024 * 1024
        const val DOWNLOAD_ATTEMPTS = 2
        const val MAX_OFFSET_CORRECTIONS = 3

        val HASH_PATTERN = Regex("^[0-9a-f]{64}$")
    }
}
