package dev.benyamin.lethe.ui.onboarding

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.library.ImportManager
import dev.benyamin.lethe.data.library.ImportProgress
import dev.benyamin.lethe.data.library.ImportResult
import dev.benyamin.lethe.data.settings.OnboardingRepository
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class OnboardingStep { Welcome, Import, Connect, Done }

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.Welcome,
    val importResult: ImportResult? = null,
    val serverConnected: Boolean = false,
    val serverName: String? = null,
    val importing: Boolean = false,
    val importProgress: ImportProgress? = null,
    val importFailed: Boolean = false,
    val finished: Boolean = false,
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val onboardingRepository: OnboardingRepository,
    private val importManager: ImportManager,
    configRepository: ServerConfigRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(OnboardingUiState())
    val state: StateFlow<OnboardingUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            configRepository.config.collect { config ->
                _state.update {
                    it.copy(
                        serverConnected = config != null,
                        serverName = config?.name,
                    )
                }
            }
        }
    }

    fun next() {
        _state.update { current -> current.copy(step = current.step.next()) }
    }

    fun back() {
        _state.update { current -> current.copy(step = current.step.previous()) }
    }

    fun importFolder(uri: Uri) {
        if (_state.value.importing) return
        viewModelScope.launch {
            _state.update {
                it.copy(importing = true, importFailed = false, importProgress = null)
            }
            runCatching {
                importManager.importTree(uri) { progress ->
                    _state.update { it.copy(importProgress = progress) }
                }
            }.onSuccess { result ->
                _state.update {
                    it.copy(
                        importing = false,
                        importProgress = null,
                        importResult = result,
                    )
                }
            }.onFailure {
                _state.update {
                    it.copy(importing = false, importProgress = null, importFailed = true)
                }
            }
        }
    }

    fun skip() = complete()

    fun finish() = complete()

    private fun complete() {
        if (_state.value.finished) return
        viewModelScope.launch {
            onboardingRepository.completeOnboarding()
            _state.update { it.copy(finished = true) }
        }
    }
}

private fun OnboardingStep.next(): OnboardingStep = when (this) {
    OnboardingStep.Welcome -> OnboardingStep.Import
    OnboardingStep.Import -> OnboardingStep.Connect
    OnboardingStep.Connect, OnboardingStep.Done -> OnboardingStep.Done
}

private fun OnboardingStep.previous(): OnboardingStep = when (this) {
    OnboardingStep.Welcome, OnboardingStep.Import -> OnboardingStep.Welcome
    OnboardingStep.Connect -> OnboardingStep.Import
    OnboardingStep.Done -> OnboardingStep.Connect
}
