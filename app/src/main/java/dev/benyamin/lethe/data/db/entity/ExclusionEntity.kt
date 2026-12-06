package dev.benyamin.lethe.data.db.entity

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "exclusions")
data class ExclusionEntity(
    @PrimaryKey val trackId: String,
    val createdAt: Long,
)
