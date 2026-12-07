package dev.benyamin.lethe.data.settings

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.NetworkType
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * Controls when audio blobs may move. Metadata always syncs on any connected
 * network; only uploads and downloads wait for a permitted one.
 *
 * [filesUnmeteredOnly] is the same decision as the inverse of [allowMetered],
 * exposed as a derived property so the two can never disagree.
 */
data class NetworkPolicy(
    val allowMetered: Boolean = false,
    val allowRoaming: Boolean = false,
) {

    val filesUnmeteredOnly: Boolean
        get() = !allowMetered

    /**
     * WorkManager can only express one network requirement. Unmetered is the
     * default; once mobile data is allowed, non-roaming is the closest
     * platform constraint, and full roaming access needs any connection.
     */
    fun transferNetworkType(): NetworkType = when {
        !allowMetered -> NetworkType.UNMETERED
        !allowRoaming -> NetworkType.NOT_ROAMING
        else -> NetworkType.CONNECTED
    }
}

/** Why a transfer pass should wait instead of moving bytes. */
enum class TransferBlock {
    Metered,
    Roaming,
    NoNetwork,
}

/** The run-time half of [NetworkPolicy], kept small for sync-engine tests. */
fun interface TransferGate {
    suspend fun blockReason(): TransferBlock?
}

/**
 * Checks the active network against the saved policy. WorkManager constraints
 * already gate scheduled work; this covers foreground syncs and the interval
 * between a policy change and the rescheduled requests.
 */
@Singleton
class NetworkPolicyGate @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
) : TransferGate {

    override suspend fun blockReason(): TransferBlock? {
        val policy = settings.networkPolicy.first()
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val network = manager.activeNetwork ?: return TransferBlock.NoNetwork
        val capabilities = manager.getNetworkCapabilities(network) ?: return TransferBlock.NoNetwork

        if (!policy.allowRoaming &&
            !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)
        ) {
            return TransferBlock.Roaming
        }
        if (!policy.allowMetered && manager.isActiveNetworkMetered) {
            return TransferBlock.Metered
        }
        return null
    }
}
