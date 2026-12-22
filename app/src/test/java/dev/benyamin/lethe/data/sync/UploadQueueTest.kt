package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.data.FakeExclusionDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.trackEntity
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UploadQueueTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var storage: LibraryStorage
    private lateinit var trackDao: FakeTrackDao
    private lateinit var exclusions: FakeExclusionDao
    private lateinit var queue: UploadQueue
    private val uploaded = mutableListOf<String>()
    private val failures = mutableMapOf<String, SyncError>()

    @Before
    fun setUp() {
        storage = UploadTestStorage(temporaryFolder.newFolder("library"))
        trackDao = FakeTrackDao()
        exclusions = FakeExclusionDao()
        uploaded.clear()
        failures.clear()
        queue = UploadQueue(
            trackDao = trackDao,
            exclusionDao = exclusions,
            storage = storage,
            uploader = BlobUploader { hash, _, _ ->
                uploaded += hash
                failures[hash]?.let { error -> TransferResult.Failure(hash, error) }
                    ?: TransferResult.Success(hash, 0)
            },
        )
    }

    @Test
    fun uploadsEachHashOnceAndSkipsDeletes() = runBlocking {
        add("track-1", 'a')
        add("track-2", 'a')
        add("track-3", 'b')
        add("track-4", 'c', deleted = true)

        val result = queue.drain()

        assertEquals(listOf(hash('a'), hash('b')), uploaded)
        assertEquals(setOf(hash('a'), hash('b')), result.uploaded)
        assertTrue(result.blocked.isEmpty())
    }

    @Test
    fun enqueueOrdersRequestedTracksFirst() = runBlocking {
        add("track-1", 'a')
        add("track-2", 'b')
        queue.enqueue("track-2")

        queue.drain()

        assertEquals(listOf(hash('b'), hash('a')), uploaded)
    }

    @Test
    fun missingLocalFileBlocksTheHashWithoutUploading() = runBlocking {
        add("track-1", 'a', createFile = false)

        val result = queue.drain()

        assertTrue(uploaded.isEmpty())
        assertEquals(setOf(hash('a')), result.blocked)
    }

    @Test
    fun oneFailedHashDoesNotBlockTheOthers() = runBlocking {
        add("track-1", 'a')
        add("track-2", 'b')
        failures[hash('a')] = SyncError.InvalidResponse("corrupt")

        val result = queue.drain()

        assertEquals(listOf(hash('a'), hash('b')), uploaded)
        assertEquals(setOf(hash('a')), result.blocked)
        assertEquals(setOf(hash('b')), result.uploaded)
        assertEquals(setOf(hash('a')), queue.transfers.value.failed.map { it.hash }.toSet())
    }

    @Test
    fun offlineStopsTheRemainingUploads() = runBlocking {
        add("track-1", 'a')
        add("track-2", 'b')
        failures[hash('a')] = SyncError.Offline

        val result = queue.drain()

        assertEquals(listOf(hash('a')), uploaded)
        assertEquals(setOf(hash('a'), hash('b')), result.blocked)
        assertTrue(result.uploaded.isEmpty())
    }

    @Test
    fun uploadsArtworkAlongsideAudio() = runBlocking {
        val artworkHash = hash('e')
        add("track-1", 'a', artworkHash = artworkHash, createArtwork = true)

        val result = queue.drain()

        assertEquals(listOf(hash('a'), artworkHash), uploaded)
        assertEquals(setOf(hash('a'), artworkHash), result.uploaded)
        assertTrue(result.blocked.isEmpty())
    }

    @Test
    fun aMissingArtworkFileIsSkippedWithoutBlockingTheTrack() = runBlocking {
        add("track-1", 'a', artworkHash = hash('e'), createArtwork = false)

        val result = queue.drain()

        assertEquals(listOf(hash('a')), uploaded)
        assertEquals(setOf(hash('a')), result.uploaded)
        assertTrue(result.blocked.isEmpty())
    }

    @Test
    fun artworkFailureDoesNotBlockTheAudioMutation() = runBlocking {
        val artworkHash = hash('e')
        add("track-1", 'a', artworkHash = artworkHash, createArtwork = true)
        failures[artworkHash] = SyncError.InvalidResponse("broken cover")

        val result = queue.drain()

        assertEquals(setOf(hash('a')), result.uploaded)
        assertTrue(result.blocked.isEmpty())
    }

    @Test
    fun observeExposesDistinctLiveDirtyHashes() = runBlocking {
        add("track-1", 'a')
        add("track-2", 'a')
        add("track-3", 'b', deleted = true)
        add("track-4", 'c').let { track ->
            trackDao.upsert(track.copy(dirty = false))
        }

        val requests = queue.observe().first()

        assertEquals(listOf("track-1"), requests.map { request -> request.trackId })
        assertEquals(listOf(hash('a')), requests.map { request -> request.hash })
    }

    @Test
    fun anActiveUploadExposesItsTrackAndProgress() = runBlocking {
        add("track-1", 'a')
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val liveQueue = UploadQueue(
            trackDao = trackDao,
            exclusionDao = exclusions,
            storage = storage,
            uploader = BlobUploader { hash, _, onProgress ->
                onProgress(1, 1)
                started.complete(Unit)
                release.await()
                TransferResult.Success(hash, 1)
            },
        )

        val job = launch { liveQueue.drain() }
        started.await()
        val mid = liveQueue.transfers.first { activity ->
            activity.active.any { transfer -> transfer.hash == hash('a') }
        }

        assertTrue(mid.running)
        assertEquals(1, mid.filesTotal)
        assertEquals(0, mid.filesDone)
        assertEquals(1, mid.bytesTotal)
        assertEquals(1, mid.bytesDone)
        assertEquals("Song", mid.active.single().title)
        assertEquals("Artist", mid.active.single().artist)

        release.complete(Unit)
        job.join()

        val after = liveQueue.transfers.value
        assertFalse(after.running)
        assertTrue(after.active.isEmpty())
        assertEquals(1, after.filesDone)
        assertEquals(0, after.filesFailed)
        assertEquals(1L, after.bytesDone)
    }

    private suspend fun add(
        id: String,
        hashChar: Char,
        deleted: Boolean = false,
        createFile: Boolean = true,
        artworkHash: String? = null,
        createArtwork: Boolean = false,
    ): TrackEntity {
        val track = trackEntity(id = id).copy(
            blobHash = hash(hashChar),
            artworkHash = artworkHash,
            deletedAt = if (deleted) 1_000L else null,
        )
        trackDao.upsert(track)
        if (createFile) {
            storage.fileFor(track.relativePath).apply {
                parentFile?.mkdirs()
                writeBytes(byteArrayOf(1))
            }
        }
        if (createArtwork && artworkHash != null) {
            storage.artworkFile(artworkHash).apply {
                parentFile?.mkdirs()
                writeBytes(byteArrayOf(2))
            }
        }
        return track
    }

    private fun hash(char: Char): String = char.toString().repeat(64)

    private class UploadTestStorage(root: File) : LibraryStorage {

        override val musicDir: File = File(root, "music").apply { mkdirs() }
        override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

        override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

        override fun artworkFile(hash: String): File = File(artworkDir, hash)
    }
}
