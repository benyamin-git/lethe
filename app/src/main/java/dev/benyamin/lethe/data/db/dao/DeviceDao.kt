package dev.benyamin.lethe.data.db.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import dev.benyamin.lethe.data.db.entity.DeviceEntity

@Dao
interface DeviceDao {

    @Query("SELECT * FROM devices LIMIT 1")
    suspend fun get(): DeviceEntity?

    @Upsert
    suspend fun upsert(device: DeviceEntity)

    @Query(
        "UPDATE devices SET serverDeviceCount = :serverDeviceCount, lastSyncAt = :lastSyncAt " +
            "WHERE id = :id",
    )
    suspend fun updateSyncInfo(id: String, serverDeviceCount: Int?, lastSyncAt: Long?)

    @Query("UPDATE devices SET name = :name WHERE id = :id")
    suspend fun updateName(id: String, name: String)
}
