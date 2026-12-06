package dev.benyamin.lethe.data.db.entity

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "blob_trash")
data class BlobTrashEntity(
    @PrimaryKey val hash: String,
    val reason: BlobTrashReason,
    val createdAt: Long,
    val published: Boolean,
)

enum class BlobTrashReason(val wireValue: String) {
    TagRewrite("tag_rewrite"),
    Delete("delete"),
    ;

    companion object {
        fun fromWire(value: String): BlobTrashReason =
            entries.firstOrNull { it.wireValue == value }
                ?: throw IllegalArgumentException("Unknown blob trash reason: $value")
    }
}
