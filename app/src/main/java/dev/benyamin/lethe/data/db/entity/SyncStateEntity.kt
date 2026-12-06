package dev.benyamin.lethe.data.db.entity

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val serverId: String?,
    val cursor: Long,
    val lastPullAt: Long?,
    val lastPushAt: Long?,
    val lastError: String?,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}
