package dev.benyamin.lethe.ui.sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.settings.NetworkPolicy
import dev.benyamin.lethe.data.settings.SettingsRepository
import dev.benyamin.lethe.data.sync.SyncScheduler
import dev.benyamin.lethe.work.MirrorScheduler
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Persists the transfer policy and immediately applies it: the running mirror
 * pass is replaced (partial files stay on disk) and a metadata sync starts so
 * newly allowed uploads do not wait for the periodic worker.
 */
@HiltViewModel
class NetworkSettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val mirrorScheduler: MirrorScheduler,
    private val syncScheduler: SyncScheduler,
) : ViewModel() {

    val policy: StateFlow<NetworkPolicy> = settings.networkPolicy.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = NetworkPolicy(),
    )

    fun setAllowMetered(enabled: Boolean) {
        update { policy -> policy.copy(allowMetered = enabled) }
    }

    fun setAllowRoaming(enabled: Boolean) {
        update { policy -> policy.copy(allowRoaming = enabled) }
    }

    private fun update(transform: (NetworkPolicy) -> NetworkPolicy) {
        viewModelScope.launch {
            val current = settings.networkPolicy.first()
            val next = transform(current)
            if (next == current) {
                return@launch
            }
            settings.setNetworkPolicy(next)
            mirrorScheduler.reschedule(next)
            syncScheduler.syncNow()
        }
    }
}
