package dev.benyamin.lethe.data.library

import android.annotation.SuppressLint
import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.benyamin.lethe.data.sync.FreeSpace
import dev.benyamin.lethe.data.tags.TagFileWriter
import dev.benyamin.lethe.data.tags.TagLibFileWriter
import dev.benyamin.lethe.data.tags.TagLibTagReader
import dev.benyamin.lethe.data.tags.TagReader
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

interface LibraryStorage {
    val musicDir: File
    val artworkDir: File

    /** Scratch space for in-progress downloads; never scanned as library audio. */
    val downloadWorkDir: File
        get() = File(artworkDir.parentFile ?: artworkDir, "download-work").apply { mkdirs() }

    fun fileFor(relativePath: String): File
    fun artworkFile(hash: String): File
}

@Singleton
class AndroidLibraryStorage @Inject constructor(
    @ApplicationContext context: Context,
) : LibraryStorage {

    override val musicDir: File = LibraryPaths.musicDir(context).apply { mkdirs() }
    override val artworkDir: File = LibraryPaths.artworkDir(context).apply { mkdirs() }
    override val downloadWorkDir: File =
        File(context.filesDir, "download-work").apply { mkdirs() }

    override fun fileFor(relativePath: String): File = File(musicDir, relativePath)

    override fun artworkFile(hash: String): File = File(artworkDir, hash)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class LibraryModule {

    @Binds
    @Singleton
    abstract fun bindLibraryStorage(storage: AndroidLibraryStorage): LibraryStorage

    @Binds
    @Singleton
    abstract fun bindSafImport(safImport: AndroidSafImport): SafImport

    @Binds
    @Singleton
    abstract fun bindSafExport(safExport: AndroidSafExport): SafExport

    @Binds
    @Singleton
    abstract fun bindRescanScheduler(scheduler: WorkManagerRescanScheduler): RescanScheduler

    @Binds
    @Singleton
    abstract fun bindTagReader(tagReader: TagLibTagReader): TagReader

    @Binds
    @Singleton
    abstract fun bindTagFileWriter(writer: TagLibFileWriter): TagFileWriter

    companion object {

        @SuppressLint("UsableSpace")
        @Provides
        @Singleton
        fun provideFreeSpace(storage: LibraryStorage): FreeSpace =
            // Plain free space, not allocatable bytes: a warning that depends
            // on clearing caches would be too optimistic for a full mirror.
            FreeSpace { storage.musicDir.usableSpace }
    }
}
