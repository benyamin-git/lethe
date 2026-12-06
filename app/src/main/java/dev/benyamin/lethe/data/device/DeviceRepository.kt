package dev.benyamin.lethe.data.device

import android.os.Build
import dev.benyamin.lethe.data.db.LetheDatabase
import dev.benyamin.lethe.data.db.entity.DeviceEntity
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * Owns the local device identity. The ID is generated once and persisted in
 * [DeviceEntity]; it is local-only and never included in an app-data archive.
 */
@Singleton
class DeviceRepository @Inject constructor(
    private val database: LetheDatabase,
) {
    private val deviceId: String by lazy {
        runBlocking(Dispatchers.IO) { loadOrCreateDeviceId() }
    }

    fun deviceId(): String = deviceId

    private suspend fun loadOrCreateDeviceId(): String {
        database.deviceDao().get()?.let { return it.id }

        val id = UUID.randomUUID().toString()
        database.deviceDao().upsert(
            DeviceEntity(
                id = id,
                name = Build.MODEL ?: "Android device",
                createdAt = System.currentTimeMillis(),
                serverDeviceCount = null,
                lastSyncAt = null,
            ),
        )
        return id
    }
}
