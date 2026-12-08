package dev.benyamin.lethe

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidManifestPermissionsTest {

    @Test
    fun declaresLocalNetworkPermissionForAndroid17() {
        val manifest = sequenceOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
        ).firstOrNull(File::isFile)
        assertTrue("AndroidManifest.xml not found", manifest != null)
        assertTrue(
            "Android 17 needs ACCESS_LOCAL_NETWORK to reach a server on the LAN",
            manifest!!.readText().contains("android.permission.ACCESS_LOCAL_NETWORK"),
        )
    }
}
