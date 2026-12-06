package dev.benyamin.lethe.data.db.entity

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long,
    val serverDeviceCount: Int?,
    val lastSyncAt: Long?,
)
