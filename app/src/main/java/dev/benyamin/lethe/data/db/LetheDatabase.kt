package dev.benyamin.lethe.data.db

import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.ColumnTypeConverters
import androidx.room3.DaoReturnTypeConverters
import androidx.room3.paging.PagingSourceDaoReturnTypeConverter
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
import dev.benyamin.lethe.data.db.entity.BlobTrashEntity
import dev.benyamin.lethe.data.db.entity.BlobTransferEntity
import dev.benyamin.lethe.data.db.entity.ConflictEntity
import dev.benyamin.lethe.data.db.entity.DeviceEntity
import dev.benyamin.lethe.data.db.entity.DownloadItemEntity
import dev.benyamin.lethe.data.db.entity.ExclusionEntity
import dev.benyamin.lethe.data.db.entity.FolderEntity
import dev.benyamin.lethe.data.db.entity.PlayEventEntity
import dev.benyamin.lethe.data.db.entity.PlayerStateEntity
import dev.benyamin.lethe.data.db.entity.PlaylistEntity
import dev.benyamin.lethe.data.db.entity.PlaylistItemEntity
import dev.benyamin.lethe.data.db.entity.QueueItemEntity
import dev.benyamin.lethe.data.db.entity.SyncStateEntity
import dev.benyamin.lethe.data.db.entity.TrackEntity
import dev.benyamin.lethe.data.db.entity.TrackFtsEntity

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        PlayEventEntity::class,
        DeviceEntity::class,
        ConflictEntity::class,
        ExclusionEntity::class,
        FolderEntity::class,
        QueueItemEntity::class,
        PlayerStateEntity::class,
        SyncStateEntity::class,
        BlobTransferEntity::class,
        BlobTrashEntity::class,
        TrackFtsEntity::class,
        DownloadItemEntity::class,
    ],
    version = 6,
    exportSchema = true,
)
@ColumnTypeConverters(Converters::class)
@DaoReturnTypeConverters(PagingSourceDaoReturnTypeConverter::class)
abstract class LetheDatabase : RoomDatabase() {

    abstract fun trackDao(): TrackDao

    abstract fun trackFtsDao(): TrackFtsDao

    abstract fun playlistDao(): PlaylistDao

    abstract fun playEventDao(): PlayEventDao

    abstract fun deviceDao(): DeviceDao

    abstract fun conflictDao(): ConflictDao

    abstract fun exclusionDao(): ExclusionDao

    abstract fun folderDao(): FolderDao

    abstract fun queueDao(): QueueDao

    abstract fun syncStateDao(): SyncStateDao

    abstract fun blobTransferDao(): BlobTransferDao

    abstract fun blobTrashDao(): BlobTrashDao

    abstract fun archiveDao(): ArchiveDao

    abstract fun downloadDao(): DownloadDao
}
