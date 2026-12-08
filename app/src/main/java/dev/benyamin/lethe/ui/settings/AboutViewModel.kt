package dev.benyamin.lethe.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.BuildConfig
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import dev.benyamin.lethe.data.sync.ServerUrlSelector
import dev.benyamin.lethe.data.sync.SyncApiFactory
import dev.benyamin.lethe.data.sync.SyncError
import dev.benyamin.lethe.data.sync.SyncException
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AboutServerUi(
    val name: String,
    val url: String,
    val version: String? = null,
    val loading: Boolean = false,
    val unavailable: Boolean = false,
)

data class AboutUiState(
    val version: String = BuildConfig.VERSION_NAME,
    val versionCode: Int = BuildConfig.VERSION_CODE,
    val server: AboutServerUi? = null,
)

/**
 * App version plus the version of the configured server. `/version` is
 * unauthenticated, but it is still fetched through the sync client so the
 * configured URL order and TLS behavior match the rest of the app.
 */
@HiltViewModel
class AboutViewModel @Inject constructor(
    private val configRepository: ServerConfigRepository,
    private val selector: ServerUrlSelector,
    private val apiFactory: SyncApiFactory,
) : ViewModel() {

    private val _state = MutableStateFlow(AboutUiState())
    val state: StateFlow<AboutUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            configRepository.config.collectLatest { config ->
                if (config == null) {
                    _state.update { it.copy(server = null) }
                    return@collectLatest
                }
                val url = selector.current() ?: config.urls.firstOrNull().orEmpty()
                _state.update { current ->
                    current.copy(
                        server = AboutServerUi(
                            name = config.name,
                            url = url,
                            loading = true,
                        ),
                    )
                }
                if (url.isEmpty() || configRepository.authRevoked.first()) {
                    updateServer(url) { it.copy(loading = false, unavailable = true) }
                    return@collectLatest
                }
                try {
                    val version = apiFactory.create(url).version()
                    selector.markSuccess(url)
                    updateServer(url) {
                        it.copy(
                            version = version.version,
                            loading = false,
                            unavailable = false,
                        )
                    }
                } catch (error: SyncException) {
                    if (error.error == SyncError.TokenRevoked) {
                        configRepository.markAuthRevoked()
                    }
                    updateServer(url) { it.copy(loading = false, unavailable = true) }
                }
            }
        }
    }

    /**
     * Applies a version result only while the same server URL is still active,
     * so a slow request cannot label a newly configured server with the old
     * server's version.
     */
    private fun updateServer(url: String, transform: (AboutServerUi) -> AboutServerUi) {
        _state.update { current ->
            val active = current.server
            if (active?.url == url) current.copy(server = transform(active)) else current
        }
    }
}
