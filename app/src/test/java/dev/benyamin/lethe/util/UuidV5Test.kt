package dev.benyamin.lethe.util

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test

class UuidV5Test {

    private val namespaceUrl = UUID.fromString("6ba7b811-9dad-11d1-80b4-00c04fd430c8")

    @Test
    fun namespaceMatchesTheDocumentedConstant() {
        assertEquals(
            UUID.fromString("4637d1ef-eb91-5887-92c3-8b06d48fb983"),
            uuid5(namespaceUrl, "https://github.com/benyamin-git/lethe"),
        )
    }

    @Test
    fun trackIdsAreStableForKnownHashes() {
        assertEquals(
            "5f1d0796-396a-59f1-b3ff-ca976df34742",
            trackIdForSha256("abc"),
        )
        assertEquals(
            "73e8b396-0f55-5067-bc20-f42a8b0744bd",
            trackIdForSha256(
                "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            ),
        )
    }

    @Test
    fun setsVersionFiveAndRfcVariantBits() {
        val uuid = uuid5(namespaceUrl, "https://github.com/benyamin-git/lethe")
        assertEquals(5, uuid.version())
        assertEquals(2, uuid.variant())
    }
}
