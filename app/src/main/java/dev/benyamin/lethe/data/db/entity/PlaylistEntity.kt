package dev.benyamin.lethe.data.db.entity

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "playlists",
    indices = [
        Index(value = ["name"]),
        Index(value = ["dirty"]),
        Index(value = ["deletedAt"]),
    ],
)
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val baseRevision: Long?,
    val dirty: Boolean,
    val deletedAt: Long?,
)
