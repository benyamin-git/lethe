package dev.benyamin.lethe.data.db.entity

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "player_state")
data class PlayerStateEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val currentItemId: String?,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeat: String,
    val updatedAt: Long,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}
