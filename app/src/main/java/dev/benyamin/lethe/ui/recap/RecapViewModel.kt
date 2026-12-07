package dev.benyamin.lethe.ui.recap

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.recap.Recap
import dev.benyamin.lethe.data.recap.RecapImageRenderer
import dev.benyamin.lethe.data.recap.RecapPage
import dev.benyamin.lethe.data.recap.RecapRepository
import dev.benyamin.lethe.data.settings.ThemeRepository
import dev.benyamin.lethe.navigation.YEAR_REVIEW_YEAR_ARG
import dev.benyamin.lethe.playback.PlaybackController
import java.io.File
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RecapUiState(
    val year: Int,
    val loading: Boolean = true,
    val recap: Recap? = null,
)

data class RecapActions(
    val close: () -> Unit = {},
    val share: (RecapPage) -> Unit = {},
    val playSong: (String) -> Unit = {},
)

@HiltViewModel
class RecapViewModel @Inject constructor(
    private val repository: RecapRepository,
    private val renderer: RecapImageRenderer,
    private val themeRepository: ThemeRepository,
    private val playbackController: PlaybackController,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val year: Int = savedStateHandle.get<Int>(YEAR_REVIEW_YEAR_ARG)
        ?: LocalDate.now().year

    private val _state = MutableStateFlow(RecapUiState(year = year))
    val state: StateFlow<RecapUiState> = _state.asStateFlow()

    private val _shareFile = MutableStateFlow<File?>(null)
    val shareFile: StateFlow<File?> = _shareFile.asStateFlow()

    init {
        viewModelScope.launch {
            val recap = runCatching { repository.load(year) }.getOrNull()
            _state.value = RecapUiState(year = year, loading = false, recap = recap)
        }
    }

    fun share(page: RecapPage) {
        viewModelScope.launch {
            val theme = themeRepository.theme.first()
            val file = withContext(Dispatchers.IO) {
                runCatching { renderer.write(page, theme) }.getOrNull()
            } ?: return@launch
            _shareFile.value = file
        }
    }

    fun onShareHandled() {
        _shareFile.value = null
    }

    fun playSong(trackId: String) {
        playbackController.playTracks(listOf(trackId), startIndex = 0, shuffle = false)
    }
}
