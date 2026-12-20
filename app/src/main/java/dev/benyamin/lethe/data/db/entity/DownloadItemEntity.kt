package dev.benyamin.lethe.data.db.entity

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "download_items",
    indices = [
        Index(value = ["status"]),
        Index(value = ["completedAt"]),
        Index(value = ["youtubeId"]),
        Index(value = ["batchId"]),
    ],
)
data class DownloadItemEntity(
    @PrimaryKey val id: String,
    val batchId: String,
    val batchTotal: Int,
    val youtubeId: String,
    val sourceUrl: String,
    val kind: String,
    val title: String,
    val artist: String,
    val channel: String,
    val playlistTitle: String?,
    val playlistIndex: Int?,
    val durationMs: Long,
    val thumbnailUrl: String?,
    val format: String,
    val embedTags: Boolean,
    val status: String,
    val progress: Int = 0,
    val etaSeconds: Long? = null,
    val errorKind: String? = null,
    val trackId: String? = null,
    val blobHash: String? = null,
    val artworkHash: String? = null,
    val createdAt: Long,
    val startedAt: Long? = null,
    val completedAt: Long? = null,
    val updatedAt: Long,
)
