package dev.benyamin.lethe.data.settings

import androidx.work.NetworkType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkPolicyTest {

    @Test
    fun everyPolicyCombinationMapsToTheClosestWorkManagerConstraint() {
        val cases = listOf(
            Triple(false, false, NetworkType.UNMETERED),
            Triple(false, true, NetworkType.UNMETERED),
            Triple(true, false, NetworkType.NOT_ROAMING),
            Triple(true, true, NetworkType.CONNECTED),
        )

        for ((metered, roaming, expected) in cases) {
            val policy = NetworkPolicy(allowMetered = metered, allowRoaming = roaming)
            assertEquals(
                "metered=$metered roaming=$roaming",
                expected,
                policy.transferNetworkType(),
            )
        }
    }

    @Test
    fun audioTransfersAreUnmeteredByDefault() {
        val policy = NetworkPolicy()

        assertTrue(policy.filesUnmeteredOnly)
        assertEquals(NetworkType.UNMETERED, policy.transferNetworkType())
    }

    @Test
    fun allowingMobileDataTurnsOffTheUnmeteredOnlyMirror() {
        val policy = NetworkPolicy(allowMetered = true)

        assertFalse(policy.filesUnmeteredOnly)
        assertEquals(NetworkType.NOT_ROAMING, policy.transferNetworkType())
    }

    @Test
    fun roamingPermissionAloneDoesNotAllowMeteredNetworks() {
        val policy = NetworkPolicy(allowRoaming = true)

        assertTrue(policy.filesUnmeteredOnly)
        assertEquals(NetworkType.UNMETERED, policy.transferNetworkType())
    }
}
