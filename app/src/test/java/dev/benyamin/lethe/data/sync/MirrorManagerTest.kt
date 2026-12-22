package dev.benyamin.lethe.data.sync

import dev.benyamin.lethe.data.FakeExclusionDao
import dev.benyamin.lethe.data.FakeTrackDao
import dev.benyamin.lethe.data.db.entity.ExclusionEntity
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

class MirrorManagerTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var storage: MirrorTestStorage
    private lateinit var trackDao: FakeTrackDao
    private lateinit var exclusions: FakeExclusionDao
    private var freeBytes = DEFAULT_FREE
    private lateinit var mirror: MirrorManager

    @Before
    fun setUp() {
        storage = MirrorTestStorage(temporaryFolder.newFolder("library"))
        trackDao = FakeTrackDao()
        exclusions = FakeExclusionDao()
        mirror = MirrorManager(
            trackDao = trackDao,
            exclusionDao = exclusions,
            storage = storage,
            preflight = StoragePreflight(FreeSpace { freeBytes }),
            downloadQueue = DownloadQueue(
                BlobDownloader { hash, _, _ -> TransferResult.Success(hash, 0) },
            ),
            gate = MirrorGate { true },
        )
    }

    @Test
    fun missingAudioAndArtworkArePlanned() = runBlocking {
        trackDao.upsert(
            trackEntity(id = "track-1", title = "Nightfall", artist = "Aria Dial")
                .copy(
                    blobHash = HASH_A,
                    fileSize = 1_024,
                    artworkHash = HASH_ART,
                    filePath = "",
                ),
        )

        val plan = mirror.plan()

        assertEquals(2, plan.missing.size)
        val audio = plan.missing.single { ref -> ref.kind == BlobKind.Audio }
        assertEquals(HASH_A, audio.hash)
        assertEquals(1_024L, audio.size)
        assertEquals("track-1", audio.trackId)
        assertEquals("Root/track-1.flac", audio.relativePath)
        assertEquals("Nightfall", audio.title)
        assertEquals("Aria Dial", audio.artist)
        val artwork = plan.missing.single { ref -> ref.kind == BlobKind.Artwork }
        assertEquals(HASH_ART, artwork.hash)
        assertEquals(1_024L, plan.bytesNeeded)
        assertEquals("Nightfall", artwork.title)
        assertEquals("Aria Dial", artwork.artist)
        assertEquals(plan.missing, mirror.missing.value)
    }

    @Test
    fun aLiveDownloadExposesActiveFileAndProgress() = runBlocking {
        trackDao.upsert(
            trackEntity(id = "track-1", title = "Nightfall", artist = "Aria Dial")
                .copy(
                    blobHash = HASH_A,
                    fileSize = 4,
                    artworkHash = null,
                    filePath = "",
                    relativePath = "Root/song.flac",
                ),
        )
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val liveMirror = MirrorManager(
            trackDao = trackDao,
            exclusionDao = exclusions,
            storage = storage,
            preflight = StoragePreflight(FreeSpace { freeBytes }),
            downloadQueue = DownloadQueue(
                BlobDownloader { hash, destination, onProgress ->
                    onProgress(2, 4)
                    started.complete(Unit)
                    release.await()
                    destination.parentFile?.mkdirs()
                    destination.writeBytes(byteArrayOf(1, 2, 3, 4))
                    TransferResult.Success(hash, 4)
                },
            ),
            gate = MirrorGate { true },
        )

        val plan = liveMirror.plan()
        val job = launch { liveMirror.download(plan) }
        started.await()
        val mid = liveMirror.downloads.first { activity ->
            activity.active.any { transfer -> transfer.hash == HASH_A && transfer.bytesDone == 2L }
        }

        assertTrue(mid.running)
        assertEquals(1, mid.filesTotal)
        assertEquals(0, mid.filesDone)
        assertEquals(4L, mid.bytesTotal)
        assertEquals(2L, mid.bytesDone)
        assertEquals("Nightfall", mid.active.single().title)
        assertEquals("Aria Dial", mid.active.single().artist)

        release.complete(Unit)
        job.join()

        val after = liveMirror.downloads.value
        assertFalse(after.running)
        assertTrue(after.active.isEmpty())
        assertEquals(1, after.filesDone)
        assertEquals(0, after.filesFailed)
        assertEquals(4L, after.bytesDone)
        assertTrue(liveMirror.missing.value.isEmpty())
    }

    @Test
    fun presentFilesAreNotPlanned() = runBlocking {
        val track = trackEntity(id = "track-1").copy(
            blobHash = HASH_A,
            fileSize = 3,
            artworkHash = HASH_ART,
            filePath = "",
        )
        trackDao.upsert(track)
        storage.fileFor(track.relativePath).apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }
        storage.artworkFile(HASH_ART).apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(4))
        }

        val plan = mirror.plan()

        assertTrue(plan.missing.isEmpty())
        assertEquals(0, plan.bytesNeeded)
        assertTrue(plan.canProceed)
        assertEquals(
            storage.fileFor(track.relativePath).absolutePath,
            trackDao.getById("track-1")!!.filePath,
        )
    }

    @Test
    fun aFinishedFileLeavesTheMissingListDuringThePass() = runBlocking {
        trackDao.upsert(
            trackEntity(id = "track-1").copy(
                blobHash = HASH_A,
                fileSize = 4,
                artworkHash = null,
                filePath = "",
                relativePath = "Root/one.flac",
            ),
        )
        trackDao.upsert(
            trackEntity(id = "track-2").copy(
                blobHash = HASH_B,
                fileSize = 4,
                artworkHash = null,
                filePath = "",
                relativePath = "Root/two.flac",
            ),
        )
        val slowStarted = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val live = MirrorManager(
            trackDao = trackDao,
            exclusionDao = exclusions,
            storage = storage,
            preflight = StoragePreflight(FreeSpace { freeBytes }),
            downloadQueue = DownloadQueue(
                BlobDownloader { hash, destination, _ ->
                    if (hash == HASH_B) {
                        slowStarted.complete(Unit)
                        release.await()
                    }
                    destination.parentFile?.mkdirs()
                    destination.writeBytes(byteArrayOf(1, 2, 3, 4))
                    TransferResult.Success(hash, 4)
                },
            ),
            gate = MirrorGate { true },
        )

        val job = launch { live.download(live.plan()) }
        slowStarted.await()
        live.missing.first { list -> list.none { ref -> ref.hash == HASH_A } }

        assertTrue(live.missing.value.any { ref -> ref.hash == HASH_B })
        assertEquals(
            storage.fileFor("Root/one.flac").absolutePath,
            trackDao.getById("track-1")!!.filePath,
        )
        release.complete(Unit)
        job.join()
        assertTrue(live.missing.value.isEmpty())
    }

    @Test
    fun aWrongSizedFileIsTreatedAsMissing() = runBlocking {
        val track = trackEntity(id = "track-1").copy(
            blobHash = HASH_A,
            fileSize = 10,
            artworkHash = null,
        )
        trackDao.upsert(track)
        storage.fileFor(track.relativePath).apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }

        val plan = mirror.plan()

        assertEquals(listOf(HASH_A), plan.missing.map { ref -> ref.hash })
        assertEquals(10L, plan.bytesNeeded)
    }

    @Test
    fun excludedTracksAndTheirArtworkAreSkipped() = runBlocking {
        trackDao.upsert(
            trackEntity(id = "track-1").copy(
                blobHash = HASH_A,
                artworkHash = HASH_ART,
                filePath = "",
            ),
        )
        exclusions.insert(ExclusionEntity(trackId = "track-1", createdAt = 1))

        val plan = mirror.plan()

        assertTrue(plan.missing.isEmpty())
    }

    @Test
    fun aParkedDownloadHashIsPlannedAgainstTheLocalFile() = runBlocking {
        val track = trackEntity(id = "track-1").copy(
            blobHash = HASH_A,
            downloadHash = HASH_B,
            fileSize = 3,
            artworkHash = null,
        )
        trackDao.upsert(track)
        storage.fileFor(track.relativePath).apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }

        val plan = mirror.plan()

        val ref = plan.missing.single()
        assertEquals(HASH_B, ref.hash)
        assertEquals(0L, ref.size)
    }

    @Test
    fun aSharedRelativePathGetsTheTrackId() = runBlocking {
        trackDao.upsert(
            trackEntity(id = "track-1").copy(
                relativePath = "Shared/song.flac",
                blobHash = HASH_A,
                artworkHash = null,
                filePath = "",
            ),
        )
        trackDao.upsert(
            trackEntity(id = "track-2").copy(
                relativePath = "Shared/song.flac",
                blobHash = HASH_B,
                artworkHash = null,
                filePath = "",
            ),
        )

        val plan = mirror.plan()

        val paths = plan.missing.associate { ref -> ref.trackId to ref.relativePath }
        assertEquals("Shared/song.flac", paths["track-1"])
        assertEquals("Shared/song-track-2.flac", paths["track-2"])
    }

    @Test
    fun aPlanBelowTheMarginIsBlocked() = runBlocking {
        val track = trackEntity(id = "track-1").copy(
            blobHash = HASH_A,
            fileSize = 100,
            artworkHash = null,
            filePath = "",
        )
        trackDao.upsert(track)
        freeBytes = 100 + MIRROR_SAFETY_MARGIN_BYTES - 1

        val plan = mirror.plan()

        assertFalse(plan.canProceed)
        assertEquals(1, plan.shortfallBytes)
        assertEquals(100L, plan.bytesNeeded)
        val status = mirror.status.value
        assertTrue(status.lowStorage)
        assertEquals(1, status.missingBlobs)
        assertEquals(1, status.shortfallBytes)
    }

    @Test
    fun lowSpaceWithoutMissingBlobsIsNotAWarning() = runBlocking {
        freeBytes = MIRROR_SAFETY_MARGIN_BYTES - 1

        val plan = mirror.plan()

        assertFalse(plan.canProceed)
        assertTrue(plan.missing.isEmpty())
        assertFalse(mirror.status.value.lowStorage)
    }

    @Test
    fun aCompletedMirrorIsNotBlockedWhenSpaceRunsLow() = runBlocking {
        val track = trackEntity(id = "track-1").copy(
            relativePath = "Root/song.flac",
            blobHash = HASH_A,
            fileSize = 3,
            artworkHash = null,
            filePath = "",
        )
        trackDao.upsert(track)
        val downloading = MirrorManager(
            trackDao = trackDao,
            exclusionDao = exclusions,
            storage = storage,
            preflight = StoragePreflight(FreeSpace { freeBytes }),
            downloadQueue = DownloadQueue(
                BlobDownloader { hash, destination, _ ->
                    destination.parentFile?.mkdirs()
                    destination.writeBytes(byteArrayOf(1, 2, 3))
                    freeBytes = 0
                    TransferResult.Success(hash, 3)
                },
            ),
            gate = MirrorGate { true },
        )

        val result = downloading.download(downloading.plan())

        assertEquals(1, result.downloaded)
        assertFalse(result.blocked)
        assertFalse(downloading.status.value.lowStorage)
        assertEquals(storage.fileFor("Root/song.flac").absolutePath, trackDao.getById("track-1")!!.filePath)
    }

    @Test
    fun queuedDownloadsOnlyBecomeActiveWhenAPermitIsHeld() = runBlocking {
        for (index in 1..3) {
            trackDao.upsert(
                trackEntity(id = "track-$index").copy(
                    blobHash = index.toString().repeat(64),
                    fileSize = 4,
                    artworkHash = null,
                    filePath = "",
                    relativePath = "Root/song-$index.flac",
                ),
            )
        }
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val startedCount = java.util.concurrent.atomic.AtomicInteger()
        val cappedMirror = MirrorManager(
            trackDao = trackDao,
            exclusionDao = exclusions,
            storage = storage,
            preflight = StoragePreflight(FreeSpace { freeBytes }),
            downloadQueue = DownloadQueue(
                BlobDownloader { hash, destination, _ ->
                    if (startedCount.incrementAndGet() == 2) {
                        started.complete(Unit)
                    }
                    release.await()
                    destination.parentFile?.mkdirs()
                    destination.writeBytes(byteArrayOf(1, 2, 3, 4))
                    TransferResult.Success(hash, 4)
                },
            ),
            gate = MirrorGate { true },
        )

        val job = launch { cappedMirror.download(cappedMirror.plan()) }

        started.await()
        assertEquals(2, cappedMirror.downloads.value.active.size)
        release.complete(Unit)
        job.join()
        assertTrue(cappedMirror.downloads.value.active.isEmpty())
        assertEquals(3, cappedMirror.downloads.value.filesDone)
    }

    @Test
    fun disabledMirroringPlansNothing() = runBlocking {
        val disabled = MirrorManager(
            trackDao = trackDao,
            exclusionDao = exclusions,
            storage = storage,
            preflight = StoragePreflight(FreeSpace { 1 }),
            downloadQueue = DownloadQueue(
                BlobDownloader { hash, _, _ -> TransferResult.Success(hash, 0) },
            ),
            gate = MirrorGate { false },
        )
        trackDao.upsert(trackEntity(id = "track-1").copy(filePath = "", blobHash = HASH_A))

        val plan = disabled.plan()

        assertTrue(plan.missing.isEmpty())
        assertTrue(plan.canProceed)
    }

    private class MirrorTestStorage(root: File) : LibraryStorage {

        override val musicDir: File = File(root, "music").apply { mkdirs() }
        override val artworkDir: File = File(root, "artwork").apply { mkdirs() }

        override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

        override fun artworkFile(hash: String): File = File(artworkDir, hash)
    }

    private companion object {
        val HASH_A = "a".repeat(64)
        val HASH_B = "b".repeat(64)
        val HASH_ART = "c".repeat(64)
        const val DEFAULT_FREE = 10L * 1024 * 1024 * 1024
    }
}
