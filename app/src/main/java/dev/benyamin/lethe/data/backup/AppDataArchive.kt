package dev.benyamin.lethe.data.backup

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.documentfile.provider.DocumentFile
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.benyamin.lethe.BuildConfig
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.dao.DeviceDao
import dev.benyamin.lethe.data.library.FolderIndexer
import dev.benyamin.lethe.data.library.LibraryStorage
import dev.benyamin.lethe.data.settings.safeData
import dev.benyamin.lethe.util.Clock
import dev.benyamin.lethe.util.sha256
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val ENTRY_MANIFEST = "manifest.json"
private const val ENTRY_TRACKS = "tracks.json"
private const val ENTRY_PLAYLISTS = "playlists.json"
private const val ENTRY_EVENTS = "play_events.json"
private const val ENTRY_SETTINGS = "settings.json"
private const val ENTRY_ARTWORK_PREFIX = "artwork/"
private const val MAX_METADATA_ENTRY_BYTES = 64 * 1024 * 1024
private const val MAX_ARTWORK_ENTRY_BYTES = 32 * 1024 * 1024
private const val BACKUP_FILE_PREFIX = "lethe-backup-"

/**
 * Plain, portable app-data archive: readable JSON metadata plus artwork in a
 * ZIP. Audio is deliberately absent; a restore leaves local files alone and a
 * later mirror pass brings back anything the device is missing.
 *
 * The archive never contains the sync token, the device identity or exclusion
 * rows: those belong to this installation and are not part of [ArchiveStore].
 */
@Singleton
class AppDataArchive @Inject constructor(
    private val store: ArchiveStore,
    private val clock: Clock,
) {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
        prettyPrint = true
    }

    suspend fun exportTo(
        output: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
    ): ArchiveExportSummary = withContext(Dispatchers.IO) {
        val snapshot = store.snapshot()
        val manifest = ArchiveManifest(
            exportedAt = Instant.ofEpochMilli(clock.now()).toString(),
            appVersion = BuildConfig.VERSION_NAME,
            deviceName = store.deviceName(),
        )

        val artworkHashes = snapshot.tracks.mapNotNull { track -> track.artworkHash }.distinct()
        val artwork = artworkHashes.mapNotNull { hash ->
            store.readArtwork(hash)?.let { bytes -> hash to bytes }
        }
        artwork.forEachIndexed { index, (_, bytes) ->
            if (bytes.isNotEmpty()) {
                onProgress(index + 1, artwork.size)
            }
        }

        val itemsByPlaylist = snapshot.playlistItems.groupBy { item -> item.playlistId }
        val playlists = snapshot.playlists.map { playlist ->
            playlist.toArchive(itemsByPlaylist[playlist.id].orEmpty())
        }

        writeArchive(
            output = output,
            manifest = manifest,
            tracks = snapshot.tracks.map { track -> track.toArchive() },
            playlists = playlists,
            events = snapshot.playEvents.map { event -> event.toArchive() },
            settings = snapshot.settings.portableSettings(),
            artwork = artwork,
        )

        ArchiveExportSummary(
            tracks = snapshot.tracks.size,
            playlists = snapshot.playlists.size,
            playEvents = snapshot.playEvents.size,
            artwork = artwork.size,
        )
    }

    suspend fun preview(input: InputStream): RestorePreview = withContext(Dispatchers.IO) {
        val contents = readContents(input)
        RestorePreview(
            manifest = contents.manifest,
            tracks = contents.tracks.size,
            playlists = contents.playlists.size,
            playEvents = contents.events.size,
            artwork = contents.artworkCount,
        )
    }

    /**
     * Replaces local metadata, playlists, history and settings after the caller
     * has confirmed the preview. [inputFactory] is opened twice: once for the
     * validated JSON and once to stream artwork, so a large archive never has
     * to sit in memory.
     */
    suspend fun importFrom(
        inputFactory: () -> InputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
    ): RestoreResult = withContext(Dispatchers.IO) {
        val contents = try {
            readContents(inputFactory())
        } catch (rejected: ArchiveRejected) {
            return@withContext RestoreResult.Rejected(rejected.reason)
        } catch (error: Exception) {
            return@withContext RestoreResult.Failed(error.message)
        }

        val snapshot = ArchiveSnapshot(
            tracks = contents.tracks.map { track ->
                track.toEntity(store.audioFilePath(track.relativePath, track.fileSize))
            },
            playlists = contents.playlists.map { playlist -> playlist.toEntity() },
            playlistItems = contents.playlists.flatMap { playlist -> playlist.toItemEntities() },
            playEvents = contents.events.map { event -> event.toEntity() },
            settings = contents.settings.portableSettings(),
        )

        try {
            store.replace(snapshot)
        } catch (error: Exception) {
            return@withContext RestoreResult.Failed(error.message)
        }

        val artwork = restoreArtwork(inputFactory, contents.artworkCount, onProgress)
        RestoreResult.Success(
            tracks = snapshot.tracks.size,
            playlists = snapshot.playlists.size,
            playEvents = snapshot.playEvents.size,
            artwork = artwork,
        )
    }

    private suspend fun restoreArtwork(
        inputFactory: () -> InputStream,
        expected: Int,
        onProgress: (Int, Int) -> Unit,
    ): Int {
        if (expected == 0) {
            return 0
        }
        var restored = 0
        try {
            ZipInputStream(inputFactory()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name.cleanEntryName()
                    if (entry.isDirectory || !name.startsWith(ENTRY_ARTWORK_PREFIX)) {
                        zip.closeEntry()
                        continue
                    }
                    val file = name.removePrefix(ENTRY_ARTWORK_PREFIX)
                    val hash = file.substringBefore('.')
                    if (hash.isSha256()) {
                        val bytes = zip.readLimited(MAX_ARTWORK_ENTRY_BYTES)
                        if (bytes.isNotEmpty() && sha256(bytes) == hash) {
                            store.writeArtwork(hash, bytes)
                            restored++
                            onProgress(restored, expected)
                        }
                    }
                    zip.closeEntry()
                }
            }
        } catch (_: Exception) {
            // Metadata is already restored. A bad artwork entry must not turn
            // that into a failure; missing art is re-downloaded by the mirror.
        }
        return restored
    }

    private fun readContents(input: InputStream): ArchiveContents {
        val entries = mutableMapOf<String, ByteArray>()
        var artworkCount = 0
        try {
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name.cleanEntryName()
                    when {
                        entry.isDirectory -> Unit
                        name.startsWith(ENTRY_ARTWORK_PREFIX) -> artworkCount++
                        name == ENTRY_MANIFEST ||
                            name == ENTRY_TRACKS ||
                            name == ENTRY_PLAYLISTS ||
                            name == ENTRY_EVENTS ||
                            name == ENTRY_SETTINGS -> {
                            if (name !in entries) {
                                entries[name] = zip.readLimited(MAX_METADATA_ENTRY_BYTES)
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
        } catch (rejected: ArchiveRejected) {
            throw rejected
        } catch (error: Exception) {
            throw ArchiveRejected(RestoreRejection.Corrupt)
        }

        val manifestBytes = entries[ENTRY_MANIFEST]
            ?: throw ArchiveRejected(RestoreRejection.Format)
        val manifest = try {
            json.decodeFromString<ArchiveManifest>(manifestBytes.decodeToString())
        } catch (error: Exception) {
            throw ArchiveRejected(RestoreRejection.Corrupt)
        }
        if (manifest.format != APP_DATA_FORMAT) {
            throw ArchiveRejected(RestoreRejection.Format)
        }
        if (manifest.version !in 1..APP_DATA_VERSION) {
            throw ArchiveRejected(RestoreRejection.Version)
        }

        return ArchiveContents(
            manifest = manifest,
            tracks = decodeEntry(entries, ENTRY_TRACKS),
            playlists = decodeEntry(entries, ENTRY_PLAYLISTS),
            events = decodeEntry(entries, ENTRY_EVENTS),
            settings = decodeEntry<ArchivePreference>(entries, ENTRY_SETTINGS)
                .filter { preference -> preference.isValidForRestore() },
            artworkCount = artworkCount,
        )
    }

    private inline fun <reified T> decodeEntry(
        entries: Map<String, ByteArray>,
        name: String,
    ): List<T> {
        val bytes = entries[name] ?: throw ArchiveRejected(RestoreRejection.Corrupt)
        return try {
            json.decodeFromString<List<T>>(bytes.decodeToString())
        } catch (error: Exception) {
            throw ArchiveRejected(RestoreRejection.Corrupt)
        }
    }

    private fun writeArchive(
        output: OutputStream,
        manifest: ArchiveManifest,
        tracks: List<ArchiveTrack>,
        playlists: List<ArchivePlaylist>,
        events: List<ArchivePlayEvent>,
        settings: List<ArchivePreference>,
        artwork: List<Pair<String, ByteArray>>,
    ) {
        val time = clock.now()
        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
            zip.writeEntry(ENTRY_MANIFEST, json.encodeToString(manifest).encodeToByteArray(), time)
            zip.writeEntry(ENTRY_TRACKS, json.encodeToString(tracks).encodeToByteArray(), time)
            zip.writeEntry(ENTRY_PLAYLISTS, json.encodeToString(playlists).encodeToByteArray(), time)
            zip.writeEntry(ENTRY_EVENTS, json.encodeToString(events).encodeToByteArray(), time)
            zip.writeEntry(ENTRY_SETTINGS, json.encodeToString(settings).encodeToByteArray(), time)
            artwork.forEach { (hash, bytes) ->
                zip.writeEntry(
                    "$ENTRY_ARTWORK_PREFIX$hash.${artworkExtension(bytes)}",
                    bytes,
                    time,
                )
            }
        }
    }

    private fun ZipOutputStream.writeEntry(name: String, bytes: ByteArray, time: Long) {
        putNextEntry(ZipEntry(name).apply { this.time = time })
        write(bytes)
        closeEntry()
    }

    private fun ZipInputStream.readLimited(maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val read = read(buffer)
            if (read < 0) {
                break
            }
            total += read
            if (total > maxBytes) {
                throw ArchiveRejected(RestoreRejection.Corrupt)
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun String.cleanEntryName(): String =
        removePrefix("/").removePrefix("./")

    /** Artwork is content-addressed, so only plain lower-case SHA-256 names count. */
    private fun String.isSha256(): Boolean =
        length == 64 && all { character -> character in '0'..'9' || character in 'a'..'f' }

    private fun artworkExtension(bytes: ByteArray): String = when {
        bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() -> "jpg"
        bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() -> "png"
        bytes.size >= 12 &&
            bytes.copyOfRange(0, 4).decodeToString() == "RIFF" &&
            bytes.copyOfRange(8, 12).decodeToString() == "WEBP" -> "webp"
        else -> "bin"
    }

    private data class ArchiveContents(
        val manifest: ArchiveManifest,
        val tracks: List<ArchiveTrack>,
        val playlists: List<ArchivePlaylist>,
        val events: List<ArchivePlayEvent>,
        val settings: List<ArchivePreference>,
        val artworkCount: Int,
    )
}

/** Opens document-tree and document URIs for the archive workers. */
@Singleton
class ArchiveFiles @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun create(treeUri: Uri, fileName: String): ArchiveTarget {
        val tree = DocumentFile.fromTreeUri(context, treeUri)
            ?: error("Cannot open the selected folder")
        val document = tree.createFile("application/zip", fileName)
            ?: error("Cannot create $fileName")
        val output = context.contentResolver.openOutputStream(document.uri, "wt")
            ?: error("Cannot write $fileName")
        return ArchiveTarget(
            name = document.name ?: fileName,
            uri = document.uri,
            output = output,
        )
    }

    fun open(uri: Uri): InputStream =
        context.contentResolver.openInputStream(uri) ?: error("Cannot read the selected file")

    fun delete(uri: Uri) {
        runCatching { DocumentFile.fromSingleUri(context, uri)?.delete() }
    }

    companion object {
        fun fileName(now: Long): String = BACKUP_FILE_PREFIX + FILE_TIME.format(
            Instant.ofEpochMilli(now),
        ) + ".zip"

        private val FILE_TIME = DateTimeFormatter
            .ofPattern("yyyyMMdd-HHmmss")
            .withZone(ZoneOffset.UTC)
    }
}

data class ArchiveTarget(
    val name: String,
    val uri: Uri,
    val output: OutputStream,
)

/** The production backing for the archive: Room rows, files and settings. */
@Singleton
class RoomArchiveStore @Inject constructor(
    private val database: LetheDatabase,
    private val storage: LibraryStorage,
    private val settingsDataStore: DataStore<Preferences>,
    private val deviceDao: DeviceDao,
    private val folderIndexer: FolderIndexer,
) : ArchiveStore {

    override suspend fun snapshot(): ArchiveSnapshot = withContext(Dispatchers.IO) {
        val archiveDao = database.archiveDao()
        val preferences = settingsDataStore.safeData().first()
        ArchiveSnapshot(
            tracks = archiveDao.tracks(),
            playlists = archiveDao.playlists(),
            playlistItems = archiveDao.playlistItems(),
            playEvents = archiveDao.playEvents(),
            settings = preferences.asMap().mapNotNull { (key, value) ->
                encodePreference(key.name, value)
            },
        )
    }

    override suspend fun deviceName(): String = withContext(Dispatchers.IO) {
        deviceDao.get()?.name?.takeIf { name -> name.isNotBlank() }
            ?: android.os.Build.MODEL?.takeIf { model -> model.isNotBlank() }
            ?: "Android device"
    }

    override suspend fun audioFilePath(relativePath: String, fileSize: Long): String {
        val file = storage.fileFor(relativePath)
        return if (file.isFile && (fileSize <= 0 || file.length() == fileSize)) {
            file.absolutePath
        } else {
            ""
        }
    }

    override suspend fun replace(snapshot: ArchiveSnapshot) = withContext(Dispatchers.IO) {
        database.archiveDao().replaceAll(
            tracks = snapshot.tracks,
            playlists = snapshot.playlists,
            items = snapshot.playlistItems,
            events = snapshot.playEvents,
        )
        // Conflicts point at rows that were just replaced; keeping them would
        // leave the inbox referring to a library that no longer exists.
        database.conflictDao().deleteAll()
        // Pending blob deletions describe the library as it was before the
        // restore. Keeping them could delete a blob the restored rows need, so
        // orphaned blobs are left for the server's normal GC instead.
        database.blobTrashDao().deleteAll()

        settingsDataStore.edit { preferences ->
            preferences.clear()
            snapshot.settings.portableSettings().forEach { entry ->
                decodePreference(entry)?.let { (key, value) ->
                    preferences.putAny(key, value)
                }
            }
        }
        folderIndexer.rebuild()
    }

    override suspend fun readArtwork(hash: String): ByteArray? = withContext(Dispatchers.IO) {
        storage.artworkFile(hash).takeIf { file -> file.isFile }?.readBytes()
    }

    override suspend fun writeArtwork(hash: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val target = storage.artworkFile(hash)
        if (!target.isFile || target.length() != bytes.size.toLong()) {
            target.parentFile?.mkdirs()
            target.writeBytes(bytes)
        }
    }

    private fun encodePreference(key: String, value: Any): ArchivePreference? = when (value) {
        is Boolean -> ArchivePreference(key, "boolean", value.toString())
        is Int -> ArchivePreference(key, "int", value.toString())
        is Long -> ArchivePreference(key, "long", value.toString())
        is Float -> ArchivePreference(key, "float", value.toString())
        is Double -> ArchivePreference(key, "double", value.toString())
        is String -> ArchivePreference(key, "string", value)
        is Set<*> -> ArchivePreference(
            key,
            "string_set",
            Json.encodeToString(value.filterIsInstance<String>()),
        )
        else -> null
    }

    private fun decodePreference(
        preference: ArchivePreference,
    ): kotlin.Pair<Preferences.Key<*>, Any>? = when (preference.type) {
        "boolean" -> preference.value.toBooleanStrictOrNull()
            ?.let { kotlin.Pair(booleanPreferencesKey(preference.key), it) }
        "int" -> preference.value.toIntOrNull()
            ?.let { kotlin.Pair(intPreferencesKey(preference.key), it) }
        "long" -> preference.value.toLongOrNull()
            ?.let { kotlin.Pair(longPreferencesKey(preference.key), it) }
        "float" -> preference.value.toFloatOrNull()
            ?.let { kotlin.Pair(floatPreferencesKey(preference.key), it) }
        "double" -> preference.value.toDoubleOrNull()
            ?.let { kotlin.Pair(doublePreferencesKey(preference.key), it) }
        "string" -> kotlin.Pair(stringPreferencesKey(preference.key), preference.value)
        "string_set" -> runCatching {
            Json.decodeFromString<Set<String>>(preference.value)
        }.getOrNull()?.let { kotlin.Pair(stringSetPreferencesKey(preference.key), it) }
        else -> null
    }

    @Suppress("UNCHECKED_CAST")
    private fun MutablePreferences.putAny(key: Preferences.Key<*>, value: Any) {
        this[key as Preferences.Key<Any>] = value
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BackupModule {

    @Binds
    @Singleton
    abstract fun bindArchiveStore(store: RoomArchiveStore): ArchiveStore
}
