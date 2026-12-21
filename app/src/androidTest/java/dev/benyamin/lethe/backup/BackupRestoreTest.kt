package dev.benyamin.lethe.backup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.benyamin.lethe.data.backup.AppDataArchive
import dev.benyamin.lethe.data.backup.RestoreResult
import dev.benyamin.lethe.data.backup.RoomArchiveStore
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.BlobTrashEntity
import dev.benyamin.lethe.data.db.entity.BlobTrashReason
import dev.benyamin.lethe.data.db.entity.DeviceEntity
import dev.benyamin.lethe.data.db.entity.DownloadItemEntity
import dev.benyamin.lethe.data.db.entity.ExclusionEntity
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.library.FolderIndexer
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupRestoreTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var database: LetheDatabase
    private lateinit var storage: BackupTestStorage
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var archive: AppDataArchive
    private lateinit var scope: CoroutineScope
    private lateinit var settingsFile: File

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, LetheDatabase::class.java).build()
        storage = BackupTestStorage(
            File(context.cacheDir, "backup-restore-test").apply { deleteRecursively() },
        )
        settingsFile = File(
            context.cacheDir,
            "backup-restore-preferences/settings.preferences_pb",
        ).apply {
            parentFile?.mkdirs()
            delete()
        }
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { settingsFile },
        )
        archive = AppDataArchive(
            RoomArchiveStore(
                database = database,
                storage = storage,
                settingsDataStore = dataStore,
                deviceDao = database.deviceDao(),
                folderIndexer = FolderIndexer(database.trackDao(), database.folderDao()),
            ),
            Clock { NOW },
        )
    }

    @After
    fun tearDown() {
        database.close()
        scope.cancel()
        storage.root.deleteRecursively()
        settingsFile.parentFile?.deleteRecursively()
    }

    @Test
    fun exportClearImportRestoresMetadataSettingsAndArtwork() = runBlocking {
        val audio = storage.fileFor("Root/Album/song.flac").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(64) { index -> index.toByte() })
        }
        val artwork = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            9, 8, 7, 6,
        )
        val artworkHash = sha256(artwork)
        storage.artworkFile(artworkHash).apply {
            parentFile?.mkdirs()
            writeBytes(artwork)
        }

        database.deviceDao().upsert(
            DeviceEntity(
                id = "device-1",
                name = "My Phone",
                createdAt = NOW,
                serverDeviceCount = 1,
                lastSyncAt = NOW,
            ),
        )
        database.trackDao().upsert(
            track(
                id = "track-1",
                filePath = audio.absolutePath,
                relativePath = "Root/Album/song.flac",
                fileSize = audio.length(),
                artworkHash = artworkHash,
                blobHash = "blob-1",
            ),
        )
        database.trackDao().upsert(
            track(
                id = "track-2",
                filePath = "",
                relativePath = "Root/Album/gone.flac",
                fileSize = 128L,
                artworkHash = null,
                blobHash = "blob-2",
            ),
        )
        val playlist = PlaylistEntity(
            id = "playlist-1",
            name = "Road",
            description = null,
            createdAt = 10L,
            updatedAt = 20L,
            baseRevision = 2L,
            dirty = false,
            deletedAt = null,
        )
        database.playlistDao().replaceWithItems(
            playlist,
            listOf(
                PlaylistItemEntity("item-1", "playlist-1", "track-1", 1.0, 20L),
                PlaylistItemEntity("item-2", "playlist-1", "track-2", 2.0, 21L),
            ),
        )
        database.playEventDao().insert(
            PlayEventEntity(
                id = "event-1",
                trackId = "track-1",
                deviceId = "device-1",
                playedAtUtc = NOW,
                offsetMinutes = 60,
                durationMs = 180_000L,
                listenedMs = 180_000L,
                completed = true,
                skipped = false,
                titleSnapshot = "Song",
                artistSnapshot = "Artist",
                albumSnapshot = "Album",
                genreSnapshot = "Rock",
                artworkHashSnapshot = artworkHash,
                createdAt = NOW,
                synced = true,
            ),
        )
        database.exclusionDao().insert(ExclusionEntity("track-2", NOW))
        database.blobTrashDao().insert(
            BlobTrashEntity("blob-1", BlobTrashReason.Delete, NOW, published = false),
        )
        dataStore.edit { preferences ->
            preferences[stringPreferencesKey("theme")] = "Oled"
            preferences[booleanPreferencesKey("pause_on_headphone_disconnect")] = false
            preferences[stringPreferencesKey("recent_searches")] = "moon\nnight"
        }

        val archived = ByteArrayOutputStream().also { output -> archive.exportTo(output) }
            .toByteArray()

        // Simulate clearing app data: metadata, settings and local files go;
        // the device row and exclusions deliberately stay behind.
        database.archiveDao().replaceAll(
            tracks = emptyList(),
            playlists = emptyList(),
            items = emptyList(),
            events = emptyList(),
        )
        database.downloadDao().insertAll(
            listOf(
                DownloadItemEntity(
                    id = "stale-download",
                    batchId = "old-batch",
                    batchTotal = 1,
                    youtubeId = "dQw4w9WgXcQ",
                    sourceUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                    kind = "video",
                    title = "Stale",
                    artist = "Artist",
                    channel = "Artist",
                    playlistTitle = null,
                    playlistIndex = null,
                    durationMs = 1_000L,
                    thumbnailUrl = null,
                    format = "mp3",
                    embedTags = true,
                    status = "Completed",
                    progress = 100,
                    errorKind = null,
                    trackId = "track-1",
                    blobHash = "blob-1",
                    artworkHash = artworkHash,
                    createdAt = NOW,
                    completedAt = NOW,
                    updatedAt = NOW,
                ),
            ),
        )
        dataStore.edit { preferences -> preferences.clear() }
        storage.root.deleteRecursively()
        storage.ensureDirectories()

        val restored = archive.importFrom(inputFactory = { ByteArrayInputStream(archived) })

        assertTrue(restored is RestoreResult.Success)
        restored as RestoreResult.Success
        assertEquals(2, restored.tracks)
        assertEquals(1, restored.playlists)
        assertEquals(1, restored.playEvents)
        assertEquals(1, restored.artwork)

        assertEquals(2, database.archiveDao().tracks().size)
        val live = database.trackDao().getById("track-1")
        assertEquals("", live?.filePath)
        assertEquals("blob-1", live?.blobHash)
        assertEquals(artworkHash, live?.artworkHash)
        val missing = database.trackDao().getById("track-2")
        assertEquals("blob-2", missing?.blobHash)
        assertEquals(2, database.playlistDao().getItems("playlist-1").size)
        assertEquals(1, database.archiveDao().playEvents().size)

        val preferences = dataStore.data.first()
        assertEquals("Oled", preferences[stringPreferencesKey("theme")])
        assertEquals(false, preferences[booleanPreferencesKey("pause_on_headphone_disconnect")])
        assertEquals("moon\nnight", preferences[stringPreferencesKey("recent_searches")])

        assertTrue(storage.artworkFile(artworkHash).isFile)
        assertArrayEquals(artwork, storage.artworkFile(artworkHash).readBytes())

        assertEquals("My Phone", database.deviceDao().get()?.name)
        assertEquals(listOf("track-2"), database.exclusionDao().getAll().map { row -> row.trackId })
        assertTrue(database.blobTrashDao().pending().isEmpty())
        assertTrue(database.downloadDao().observeActive().first().isEmpty())
        assertTrue(database.downloadDao().observeRecent().first().isEmpty())
    }

    private fun track(
        id: String,
        filePath: String,
        relativePath: String,
        fileSize: Long,
        artworkHash: String?,
        blobHash: String?,
    ): TrackEntity = TrackEntity(
        id = id,
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        albumArtist = "Artist",
        year = 2026,
        trackNo = 1,
        discNo = 1,
        genre = "Rock",
        composer = null,
        comment = null,
        durationMs = 180_000L,
        format = "flac",
        sampleRate = 44_100,
        channels = 2,
        bitRate = 900_000,
        relativePath = relativePath,
        filePath = filePath,
        fileSize = fileSize,
        blobHash = blobHash,
        artworkHash = artworkHash,
        importedAt = NOW,
        addedAt = NOW,
        updatedAt = NOW,
        lastPlayedAt = null,
        baseRevision = 3L,
        dirty = false,
        deletedAt = null,
    )

    private companion object {
        const val NOW = 1_760_000_000_000L
    }
}

private class BackupTestStorage(val root: File) : LibraryStorage {

    override val musicDir: File = File(root, "music")
    override val artworkDir: File = File(root, "artwork")

    init {
        ensureDirectories()
    }

    fun ensureDirectories() {
        musicDir.mkdirs()
        artworkDir.mkdirs()
    }

    override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

    override fun artworkFile(hash: String): File = File(artworkDir, hash)
}
