package dev.benyamin.lethe.data.sync

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/**
 * Runs at most two transfers at once while serializing every hash, so two
 * tracks that share a blob never race for the same partial file.
 */
@Singleton
class DownloadQueue @Inject constructor(
    private val downloader: BlobDownloader,
) {

    private val permits = Semaphore(MAX_CONCURRENT)
    private val locks = ConcurrentHashMap<String, Mutex>()

    suspend fun download(
        ref: BlobRef,
        destination: File,
        onStart: () -> Unit = {},
        onProgress: (Long, Long) -> Unit,
    ): TransferResult {
        val lock = locks.computeIfAbsent(ref.hash) { Mutex() }
        return lock.withLock {
            permits.withPermit {
                onStart()
                downloader.download(ref.hash, destination, onProgress)
            }
        }
    }

    private companion object {
        const val MAX_CONCURRENT = 2
    }
}
