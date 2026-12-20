package dev.benyamin.lethe.data.db

import android.content.Context
import androidx.room3.Room
import dagger.Module
import dev.benyamin.lethe.data.db.dao.ArchiveDao
import dev.benyamin.lethe.data.db.dao.BlobTrashDao
import dev.benyamin.lethe.data.db.dao.BlobTransferDao
import dev.benyamin.lethe.data.db.dao.ConflictDao
import dev.benyamin.lethe.data.db.dao.DeviceDao
import dev.benyamin.lethe.data.db.dao.DownloadDao
import dev.benyamin.lethe.data.db.dao.ExclusionDao
import dev.benyamin.lethe.data.db.dao.FolderDao
import dev.benyamin.lethe.data.db.dao.PlayEventDao
import dev.benyamin.lethe.data.db.dao.PlaylistDao
import dev.benyamin.lethe.data.db.dao.QueueDao
import dev.benyamin.lethe.data.db.dao.SyncStateDao
import dev.benyamin.lethe.data.db.dao.TrackDao
import dev.benyamin.lethe.data.db.dao.TrackFtsDao
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideLetheDatabase(
        @ApplicationContext context: Context,
    ): LetheDatabase = Room.databaseBuilder(
        context,
        LetheDatabase::class.java,
        DATABASE_NAME,
    ).addMigrations(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6,
    ).build()

    @Provides
    fun provideTrackDao(database: LetheDatabase): TrackDao = database.trackDao()

    @Provides
    fun provideTrackFtsDao(database: LetheDatabase): TrackFtsDao = database.trackFtsDao()

    @Provides
    fun providePlaylistDao(database: LetheDatabase): PlaylistDao = database.playlistDao()

    @Provides
    fun providePlayEventDao(database: LetheDatabase): PlayEventDao = database.playEventDao()

    @Provides
    fun provideDeviceDao(database: LetheDatabase): DeviceDao = database.deviceDao()

    @Provides
    fun provideConflictDao(database: LetheDatabase): ConflictDao = database.conflictDao()

    @Provides
    fun provideExclusionDao(database: LetheDatabase): ExclusionDao = database.exclusionDao()

    @Provides
    fun provideFolderDao(database: LetheDatabase): FolderDao = database.folderDao()

    @Provides
    fun provideQueueDao(database: LetheDatabase): QueueDao = database.queueDao()

    @Provides
    fun provideSyncStateDao(database: LetheDatabase): SyncStateDao = database.syncStateDao()

    @Provides
    fun provideBlobTransferDao(database: LetheDatabase): BlobTransferDao = database.blobTransferDao()

    @Provides
    fun provideBlobTrashDao(database: LetheDatabase): BlobTrashDao = database.blobTrashDao()

    @Provides
    fun provideArchiveDao(database: LetheDatabase): ArchiveDao = database.archiveDao()

    @Provides
    fun provideDownloadDao(database: LetheDatabase): DownloadDao = database.downloadDao()

    private const val DATABASE_NAME = "lethe.db"
}
