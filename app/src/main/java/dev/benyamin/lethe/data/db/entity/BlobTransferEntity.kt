package dev.benyamin.lethe.data.db.entity

import androidx.room3.Entity
import androidx.room3.Index

@Entity(
    tableName = "blob_transfers",
    primaryKeys = ["hash", "direction"],
    indices = [Index(value = ["state"])],
)
data class BlobTransferEntity(
    val hash: String,
    val direction: BlobDirection,
    val offset: Long,
    val total: Long,
    val state: BlobTransferState,
    val updatedAt: Long,
)

enum class BlobDirection(val wireValue: String) {
    Upload("upload"),
    Download("download"),
    ;

    companion object {
        fun fromWire(value: String): BlobDirection =
            entries.firstOrNull { it.wireValue == value }
                ?: throw IllegalArgumentException("Unknown blob direction: $value")
    }
}

enum class BlobTransferState(val wireValue: String) {
    Pending("pending"),
    InProgress("in_progress"),
    Complete("complete"),
    Failed("failed"),
    ;

    companion object {
        fun fromWire(value: String): BlobTransferState =
            entries.firstOrNull { it.wireValue == value }
                ?: throw IllegalArgumentException("Unknown blob transfer state: $value")
    }
}
