package dev.benyamin.lethe.ui.sync

import dev.benyamin.lethe.data.sync.normalizeServerUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncSetupRulesTest {

    @Test
    fun insecureHttpIsOnlyFlaggedForPlainHttpUrls() {
        assertTrue(containsInsecureHttp(listOf("http://192.168.1.100:7412")))
        assertTrue(
            containsInsecureHttp(
                listOf("https://lethe.example", "HTTP://lethe.lan:7412"),
            ),
        )
        assertFalse(containsInsecureHttp(listOf("https://lethe.example")))
        assertFalse(containsInsecureHttp(emptyList()))
    }

    @Test
    fun confirmationIsNeededOnceForPlainHttpOnly() {
        val lan = listOf("http://192.168.1.100:7412")
        val secure = listOf("https://lethe.example")

        assertTrue(requiresInsecureHttpConfirmation(lan, acknowledged = false))
        assertFalse(requiresInsecureHttpConfirmation(lan, acknowledged = true))
        assertFalse(requiresInsecureHttpConfirmation(secure, acknowledged = false))
    }

    @Test
    fun localNetworkPermissionIsRequiredOnlyWhenAndroid17BlocksIt() {
        assertTrue(
            requiresLocalNetworkPermission(sdkInt = 37, granted = false, defined = true),
        )
        assertFalse(
            requiresLocalNetworkPermission(sdkInt = 37, granted = true, defined = true),
        )
        assertFalse(
            requiresLocalNetworkPermission(sdkInt = 37, granted = false, defined = false),
        )
        assertFalse(
            requiresLocalNetworkPermission(sdkInt = 36, granted = false, defined = true),
        )
    }

    @Test
    fun lanUrlsAreAcceptedAndDangerousPartsAreRejected() {
        assertEquals(
            "http://192.168.1.100:7412",
            normalizeServerUrl("  http://192.168.1.100:7412/  "),
        )
        assertNull(normalizeServerUrl("lethe.lan:7412"))
        assertNull(normalizeServerUrl("http://user:secret@lethe.lan:7412"))
        assertNull(normalizeServerUrl("http://lethe.lan:7412?token=abc"))
        assertNull(normalizeServerUrl("http://lethe.lan:7412#fragment"))
    }
}
