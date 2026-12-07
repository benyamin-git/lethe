package dev.benyamin.lethe.data.sync

import java.io.OutputStream

/**
 * Binary endpoints of the sync server, separate from the JSON sync API so a
 * transfer never has to decode a sync page. All methods throw [SyncException]
 * for transport and HTTP failures.
 */
interface BlobApi {
    suspend fun head(hash: String): BlobHead?

    suspend fun createUpload(hash: String): UploadSession

    suspend fun append(
        uploadId: String,
        offset: Long,
        chunk: ByteArray,
    ): AppendOutcome

    suspend fun complete(uploadId: String): UploadedBlob

    /**
     * Streams [hash] from [offset] into [sink] and reports the number of bytes
     * copied from that offset. Returns the copied byte count.
     */
    suspend fun download(
        hash: String,
        offset: Long,
        sink: OutputStream,
        onBytes: (Long) -> Unit,
    ): Long
}

fun interface BlobApiFactory {
    fun create(baseUrl: String): BlobApi
}
