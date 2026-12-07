package dev.benyamin.lethe.data.sync

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeystoreTokenStoreTest {

    @Test
    fun tokenRoundTripsAndIsCiphertextAtRest() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = context.cacheDir.resolve("sync-${UUID.randomUUID()}.preferences_pb")
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { file }
        val store = KeystoreTokenStore(dataStore)
        val token = "super-secret-device-token"

        try {
            store.clear()
            store.put(token)

            assertEquals(token, store.get())
            val raw = file.readBytes().toString(Charsets.ISO_8859_1)
            assertFalse(raw.contains(token))

            store.clear()
            assertNull(store.get())
        } finally {
            scope.cancel()
            file.delete()
        }
    }
}
