package dev.benyamin.lethe.data.db.entity

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

@Entity(
    tableName = "folders",
    indices = [Index(value = ["importRoot"])],
)
data class FolderEntity(
    @PrimaryKey val path: String,
    val importRoot: String,
    val relativePath: String,
    val displayName: String,
    val trackCount: Int,
)
