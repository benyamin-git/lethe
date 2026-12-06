package dev.benyamin.lethe.util

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HashingTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun hashesKnownVectors() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            sha256(ByteArray(0)),
        )
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            sha256("abc".toByteArray()),
        )
    }

    @Test
    fun hashesFilesInChunks() {
        val file = temporaryFolder.newFile("large.bin")
        val bytes = ByteArray(200_000) { index -> (index % 251).toByte() }
        file.writeBytes(bytes)

        assertEquals(sha256(bytes), sha256(file))
    }

    @Test
    fun copiesAndHashesInOnePass() {
        val source = ByteArray(150_000) { index -> (index % 239).toByte() }
        val target = File(temporaryFolder.root, "copied.bin")

        val hash = source.inputStream().use { input -> copyAndSha256(input, target) }

        assertEquals(sha256(source), hash)
        assertEquals(sha256(source), sha256(target))
    }
}
