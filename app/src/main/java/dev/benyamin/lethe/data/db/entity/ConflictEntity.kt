package dev.benyamin.lethe.data.db.entity

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "conflicts",
    indices = [
        Index(value = ["entityType", "entityId"]),
        Index(value = ["createdAt"]),
    ],
)
data class ConflictEntity(
    @PrimaryKey val id: String,
    val entityType: String,
    val entityId: String,
    val field: String?,
    val mineJson: String,
    val serverJson: String,
    val baseRevision: Long?,
    val serverRevision: Long,
    val createdAt: Long,
)
