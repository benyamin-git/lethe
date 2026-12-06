package dev.benyamin.lethe.data.db

import androidx.room3.ColumnTypeConverter
import dev.benyamin.lethe.data.db.entity.BlobDirection
import dev.benyamin.lethe.data.db.entity.BlobTransferState
import dev.benyamin.lethe.data.db.entity.BlobTrashReason

class Converters {

    @ColumnTypeConverter
    fun blobDirectionToString(value: BlobDirection): String = value.wireValue

    @ColumnTypeConverter
    fun stringToBlobDirection(value: String): BlobDirection = BlobDirection.fromWire(value)

    @ColumnTypeConverter
    fun blobTransferStateToString(value: BlobTransferState): String = value.wireValue

    @ColumnTypeConverter
    fun stringToBlobTransferState(value: String): BlobTransferState =
        BlobTransferState.fromWire(value)

    @ColumnTypeConverter
    fun blobTrashReasonToString(value: BlobTrashReason): String = value.wireValue

    @ColumnTypeConverter
    fun stringToBlobTrashReason(value: String): BlobTrashReason = BlobTrashReason.fromWire(value)
}
