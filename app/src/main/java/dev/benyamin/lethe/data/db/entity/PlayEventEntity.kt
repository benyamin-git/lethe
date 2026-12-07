package dev.benyamin.lethe.data.db.entity

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "play_events",
    indices = [
        Index(value = ["trackId"]),
        Index(value = ["deviceId"]),
        Index(value = ["playedAtUtc"]),
        Index(value = ["synced"]),
        Index(value = ["playedAtUtc", "trackId"]),
        Index(value = ["trackId", "playedAtUtc"]),
    ],
)
data class PlayEventEntity(
    @PrimaryKey val id: String,
    val trackId: String,
    val deviceId: String,
    val playedAtUtc: Long,
    val offsetMinutes: Int,
    val durationMs: Long,
    val listenedMs: Long,
    val completed: Boolean,
    val skipped: Boolean,
    val titleSnapshot: String,
    val artistSnapshot: String,
    val albumSnapshot: String,
    val genreSnapshot: String?,
    val artworkHashSnapshot: String?,
    val createdAt: Long,
    val synced: Boolean,
)
