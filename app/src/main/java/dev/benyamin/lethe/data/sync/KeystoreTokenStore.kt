package dev.benyamin.lethe.data.sync

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.benyamin.lethe.data.settings.safeData
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Encrypts the sync token with a non-exportable Android Keystore key and keeps
 * only the ciphertext in DataStore. The decrypted value is cached in memory so
 * the OkHttp interceptor can add it without touching the keystore per request.
 */
@Singleton
class KeystoreTokenStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : TokenStore {

    private val mutex = Mutex()

    @Volatile
    private var cached: String? = null

    @Volatile
    private var loaded = false

    override suspend fun get(): String? {
        cached?.let { return it }
        if (loaded) return null

        return mutex.withLock {
            cached?.let { return@withLock it }
            if (loaded) return@withLock null

            val value = dataStore.safeData().first()[TOKEN]?.let(::decrypt)
            cached = value
            loaded = true
            value
        }
    }

    override suspend fun put(token: String) {
        mutex.withLock {
            dataStore.edit { preferences -> preferences[TOKEN] = encrypt(token) }
            cached = token
            loaded = true
        }
    }

    override suspend fun clear() {
        mutex.withLock {
            dataStore.edit { preferences -> preferences.remove(TOKEN) }
            cached = null
            loaded = true
        }
    }

    private fun encrypt(token: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val ciphertext = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        return "${encode(cipher.iv)}:${encode(ciphertext)}"
    }

    private fun decrypt(stored: String): String? = runCatching {
        val separator = stored.indexOf(':')
        require(separator > 0)
        val iv = decode(stored.substring(0, separator))
        val ciphertext = decode(stored.substring(separator + 1))
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }.getOrNull()

    @Synchronized
    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encode(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun decode(value: String): ByteArray = Base64.decode(value, Base64.NO_WRAP)

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "lethe-sync-token"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        val TOKEN = stringPreferencesKey("sync_token_ciphertext")
    }
}
