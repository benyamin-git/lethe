package dev.benyamin.lethe.util

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID

private val LETHE_NAMESPACE: UUID =
    UUID.fromString("4637d1ef-eb91-5887-92c3-8b06d48fb983")

fun trackIdForSha256(hash: String): String = uuid5(LETHE_NAMESPACE, hash).toString()

/** Stable UUID for names in the app's namespace, used for idempotency keys. */
fun letheUuid5(name: String): String = uuid5(LETHE_NAMESPACE, name).toString()

fun uuid5(namespace: UUID, name: String): UUID {
    val digest = MessageDigest.getInstance("SHA-1")
    digest.update(namespace.toBytes())
    digest.update(name.toByteArray(Charsets.UTF_8))
    val bytes = digest.digest()
    bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x50).toByte()
    bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()
    val buffer = ByteBuffer.wrap(bytes)
    return UUID(buffer.long, buffer.long)
}

private fun UUID.toBytes(): ByteArray = ByteBuffer.allocate(16)
    .putLong(mostSignificantBits)
    .putLong(leastSignificantBits)
    .array()
