package dev.benyamin.lethe.data.db.entity

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "queue_items",
    indices = [
        Index(value = ["trackId"]),
        Index(value = ["originalPosition"]),
        Index(value = ["shufflePosition"]),
    ],
)
data class QueueItemEntity(
    @PrimaryKey val id: String,
    val trackId: String,
    val originalPosition: Int,
    val shufflePosition: Int,
    val addedAt: Long,
)
