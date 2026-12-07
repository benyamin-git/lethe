package dev.benyamin.lethe.data.sync

import javax.inject.Inject
import javax.inject.Singleton

/** Supplied by the device storage so tests can control the free-space reading. */
fun interface FreeSpace {
    fun bytes(): Long
}

/** Keeps playback working when a mirror download would fill the device. */
const val MIRROR_SAFETY_MARGIN_BYTES: Long = 256L * 1024 * 1024

data class StorageAssessment(
    val requiredBytes: Long,
    val freeBytes: Long,
    val shortfallBytes: Long,
    val canProceed: Boolean,
)

/** Adds the fixed safety margin to a download estimate before approving it. */
@Singleton
class StoragePreflight @Inject constructor(
    private val freeSpace: FreeSpace,
) {

    fun freeBytes(): Long = freeSpace.bytes()

    fun assess(bytesNeeded: Long, freeBytes: Long = freeBytes()): StorageAssessment {
        val needed = bytesNeeded.coerceAtLeast(0)
        val required = needed + MIRROR_SAFETY_MARGIN_BYTES
        val shortfall = (required - freeBytes).coerceAtLeast(0)
        return StorageAssessment(
            requiredBytes = required,
            freeBytes = freeBytes,
            shortfallBytes = shortfall,
            canProceed = shortfall == 0L,
        )
    }
}
