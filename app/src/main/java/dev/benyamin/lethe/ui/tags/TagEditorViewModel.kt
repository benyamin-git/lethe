package dev.benyamin.lethe.ui.tags

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.tags.FieldChange
import dev.benyamin.lethe.data.tags.TagField
import dev.benyamin.lethe.data.tags.TagPatch
import dev.benyamin.lethe.data.tags.TagRepository
import dev.benyamin.lethe.data.tags.numberChange
import dev.benyamin.lethe.data.tags.optionalTextChange
import dev.benyamin.lethe.data.tags.requiredTextChange
import dev.benyamin.lethe.data.tags.validateArtwork
import dev.benyamin.lethe.work.TagWriteScheduler
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class TagEditorError {
    ArtworkType,
    ArtworkRead,
    InvalidYear,
    InvalidNumber,
    SaveFailed,
    WriteFailed,
}

data class TagEditorUiState(
    val loading: Boolean = true,
    val track: Track? = null,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val year: String = "",
    val trackNo: String = "",
    val discNo: String = "",
    val genre: String = "",
    val composer: String = "",
    val comment: String = "",
    val artworkHash: String? = null,
    val artworkRemoved: Boolean = false,
    val pendingArtwork: ByteArray? = null,
    val artworkError: TagEditorError? = null,
    val error: TagEditorError? = null,
    val saving: Boolean = false,
    val saved: Boolean = false,
    val dirty: Boolean = false,
)

data class TagEditorActions(
    val onFieldChanged: (TagField, String) -> Unit,
    val onArtworkPicked: (ByteArray?) -> Unit,
    val onRemoveArtwork: () -> Unit,
    val save: () -> Unit,
    val writeToFile: () -> Unit = {},
)

@HiltViewModel
class TagEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val tagRepository: TagRepository,
    private val tagWriteScheduler: TagWriteScheduler,
) : ViewModel() {

    private val trackId: String = checkNotNull(savedStateHandle.get<String>("trackId"))
    private var original: Track? = null
    private val mutableState = MutableStateFlow(TagEditorUiState())
    val state: StateFlow<TagEditorUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            val track = runCatching { tagRepository.track(trackId) }.getOrNull()
            original = track
            mutableState.value = if (track == null) {
                TagEditorUiState(loading = false)
            } else {
                TagEditorUiState(
                    loading = false,
                    track = track,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    albumArtist = track.albumArtist,
                    year = track.year?.toString().orEmpty(),
                    trackNo = track.trackNo?.toString().orEmpty(),
                    discNo = track.discNo?.toString().orEmpty(),
                    genre = track.genre.orEmpty(),
                    composer = track.composer.orEmpty(),
                    comment = track.comment.orEmpty(),
                    artworkHash = track.artworkHash,
                )
            }
        }
    }

    fun onFieldChanged(field: TagField, value: String) {
        mutableState.update { state ->
            when (field) {
                TagField.Title -> state.copy(title = value)
                TagField.Artist -> state.copy(artist = value)
                TagField.Album -> state.copy(album = value)
                TagField.AlbumArtist -> state.copy(albumArtist = value)
                TagField.Year -> state.copy(year = value)
                TagField.TrackNo -> state.copy(trackNo = value)
                TagField.DiscNo -> state.copy(discNo = value)
                TagField.Genre -> state.copy(genre = value)
                TagField.Composer -> state.copy(composer = value)
                TagField.Comment -> state.copy(comment = value)
            }.copy(error = null).refreshDirty()
        }
    }

    fun onArtworkPicked(bytes: ByteArray?) {
        if (bytes == null) {
            mutableState.update { state -> state.copy(artworkError = TagEditorError.ArtworkRead) }
            return
        }
        if (validateArtwork(bytes).isFailure) {
            mutableState.update { state -> state.copy(artworkError = TagEditorError.ArtworkType) }
            return
        }
        mutableState.update { state ->
            state.copy(
                pendingArtwork = bytes,
                artworkRemoved = false,
                artworkHash = state.track?.artworkHash,
                artworkError = null,
            ).refreshDirty()
        }
    }

    fun onRemoveArtwork() {
        mutableState.update { state ->
            state.copy(
                pendingArtwork = null,
                artworkRemoved = state.track?.artworkHash != null,
                artworkError = null,
            ).refreshDirty()
        }
    }

    fun save() {
        val current = mutableState.value
        val track = current.track ?: return
        if (current.saving || !current.dirty) {
            return
        }
        val patch = when (val build = buildPatch(current, track)) {
            is PatchBuild.Invalid -> {
                mutableState.update { state -> state.copy(error = build.error) }
                return
            }
            is PatchBuild.Ready -> build.patch
        }

        mutableState.update { state -> state.copy(saving = true, error = null) }
        viewModelScope.launch {
            val result = runCatching { tagRepository.applyPatch(track.id, patch) }
            mutableState.update { state ->
                result.fold(
                    onSuccess = { updated ->
                        original = updated
                        state.savedAs(updated)
                    },
                    onFailure = {
                        state.copy(saving = false, error = TagEditorError.SaveFailed)
                    },
                )
            }
        }
    }

    /**
     * Saves pending edits, then queues one file rewrite. The track ID survives
     * the rewrite; the worker replaces the canonical blob hash in the background.
     */
    fun writeToFile() {
        val current = mutableState.value
        val track = current.track ?: return
        if (current.saving) {
            return
        }
        val patch = when (val build = buildPatch(current, track)) {
            is PatchBuild.Invalid -> {
                mutableState.update { state -> state.copy(error = build.error) }
                return
            }
            is PatchBuild.Ready -> build.patch
        }

        mutableState.update { state -> state.copy(saving = true, error = null) }
        viewModelScope.launch {
            val result = if (current.dirty) {
                runCatching { tagRepository.applyPatch(track.id, patch) }
            } else {
                Result.success(track)
            }
            mutableState.update { state ->
                result.fold(
                    onSuccess = { updated ->
                        if (!tagWriteScheduler.enqueue(track.id)) {
                            state.copy(saving = false, error = TagEditorError.WriteFailed)
                        } else {
                            original = updated
                            state.savedAs(updated)
                        }
                    },
                    onFailure = {
                        state.copy(saving = false, error = TagEditorError.SaveFailed)
                    },
                )
            }
        }
    }

    private fun TagEditorUiState.savedAs(updated: Track): TagEditorUiState = copy(
        track = updated,
        title = updated.title,
        artist = updated.artist,
        album = updated.album,
        albumArtist = updated.albumArtist,
        year = updated.year?.toString().orEmpty(),
        trackNo = updated.trackNo?.toString().orEmpty(),
        discNo = updated.discNo?.toString().orEmpty(),
        genre = updated.genre.orEmpty(),
        composer = updated.composer.orEmpty(),
        comment = updated.comment.orEmpty(),
        artworkHash = updated.artworkHash,
        artworkRemoved = false,
        pendingArtwork = null,
        saving = false,
        saved = true,
        dirty = false,
    )

    private fun buildPatch(state: TagEditorUiState, track: Track): PatchBuild {
        val year = parseYear(state.year)
        if (year.isFailure) {
            return PatchBuild.Invalid(TagEditorError.InvalidYear)
        }
        val trackNo = parsePositive(state.trackNo)
        val discNo = parsePositive(state.discNo)
        if (trackNo.isFailure || discNo.isFailure) {
            return PatchBuild.Invalid(TagEditorError.InvalidNumber)
        }
        return PatchBuild.Ready(
            TagPatch(
                title = requiredTextChange(state.title, track.title),
                artist = requiredTextChange(state.artist, track.artist),
                album = requiredTextChange(state.album, track.album),
                albumArtist = requiredTextChange(state.albumArtist, track.albumArtist),
                year = numberChange(year.getOrNull(), track.year),
                trackNo = numberChange(trackNo.getOrNull(), track.trackNo),
                discNo = numberChange(discNo.getOrNull(), track.discNo),
                genre = optionalTextChange(state.genre, track.genre),
                composer = optionalTextChange(state.composer, track.composer),
                comment = optionalTextChange(state.comment, track.comment),
                artwork = when {
                    state.pendingArtwork != null -> FieldChange.Set(state.pendingArtwork)
                    state.artworkRemoved -> FieldChange.Clear
                    else -> FieldChange.Unchanged
                },
            ),
        )
    }

    private sealed interface PatchBuild {
        data class Ready(val patch: TagPatch) : PatchBuild
        data class Invalid(val error: TagEditorError) : PatchBuild
    }

    private fun TagEditorUiState.refreshDirty(): TagEditorUiState {
        val track = original ?: return copy(dirty = false)
        return copy(
            dirty = title.trim() != track.title.trim() ||
                artist.trim() != track.artist.trim() ||
                album.trim() != track.album.trim() ||
                albumArtist.trim() != track.albumArtist.trim() ||
                year.trim() != track.year?.toString().orEmpty() ||
                trackNo.trim() != track.trackNo?.toString().orEmpty() ||
                discNo.trim() != track.discNo?.toString().orEmpty() ||
                genre.trim() != track.genre.orEmpty().trim() ||
                composer.trim() != track.composer.orEmpty().trim() ||
                comment.trim() != track.comment.orEmpty().trim() ||
                pendingArtwork != null ||
                (artworkRemoved && track.artworkHash != null),
        )
    }

    private fun parseYear(raw: String): Result<Int?> {
        val text = raw.trim()
        if (text.isEmpty()) {
            return Result.success(null)
        }
        val value = text.toIntOrNull()
        return if (value != null && value in 1..9999) {
            Result.success(value)
        } else {
            Result.failure(IllegalArgumentException("Invalid year"))
        }
    }

    private fun parsePositive(raw: String): Result<Int?> {
        val text = raw.trim()
        if (text.isEmpty()) {
            return Result.success(null)
        }
        val value = text.toIntOrNull()
        return if (value != null && value > 0) {
            Result.success(value)
        } else {
            Result.failure(IllegalArgumentException("Invalid number"))
        }
    }
}
