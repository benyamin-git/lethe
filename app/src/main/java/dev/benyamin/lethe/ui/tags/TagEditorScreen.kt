package dev.benyamin.lethe.ui.tags

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.Track
import dev.benyamin.lethe.data.tags.TagField
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.SectionHeader
import dev.benyamin.lethe.ui.components.formatTime
import dev.benyamin.lethe.ui.components.metaLine
import dev.benyamin.lethe.ui.theme.GlassChromeStack
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.hazeContentSource
import java.util.Locale
import dev.benyamin.lethe.ui.theme.screenBackground
import dev.benyamin.lethe.ui.theme.letheTintColor

@Composable
fun TagEditorScreen(
    state: TagEditorUiState,
    actions: TagEditorActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .screenBackground()
            .testTag("tag-screen"),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            when {
                state.loading -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 52.dp)
                        .testTag("tag-loading"),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = colors.primary)
                }

                state.track == null -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 52.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        title = stringResource(R.string.tag_missing),
                        body = stringResource(R.string.tag_missing_body),
                    )
                }

                else -> {
                    EditorFields(
                        state = state,
                        track = state.track!!,
                        actions = actions,
                        topInset = 52.dp,
                        modifier = Modifier.weight(1f),
                    )
                    GlassChromeStack(modifier = Modifier.fillMaxWidth()) {
                        BottomActions(
                            state = state,
                            actions = actions,
                            onBack = onBack,
                        )
                    }
                }
            }
        }
        GlassChromeStack(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
        ) {
            EditorHeader(onBack = onBack)
        }
    }
}

@Composable
private fun EditorHeader(onBack: () -> Unit) {
    val colors = LocalLetheColors.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        contentAlignment = Alignment.Center,
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 4.dp)
                .testTag("tag-back"),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_back),
                contentDescription = stringResource(R.string.tag_back),
                tint = colors.onSurface,
                modifier = Modifier.size(24.dp),
            )
        }
        Text(
            text = stringResource(R.string.tag_title).uppercase(Locale.ROOT),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(horizontal = 56.dp)
                .semantics { heading() },
        )
        Text(
            text = pluralStringResource(R.plurals.tag_track_count, 1, 1),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp)
                .testTag("tag-track-count"),
        )
    }
}

@Composable
private fun EditorFields(
    state: TagEditorUiState,
    track: Track,
    actions: TagEditorActions,
    modifier: Modifier = Modifier,
    topInset: Dp = 0.dp,
) {
    val colors = LocalLetheColors.current
    val meta = metaLine(
        state.artist,
        track.format.name.uppercase(Locale.ROOT),
        formatTime(track.durationMs),
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .hazeContentSource()
            .verticalScroll(rememberScrollState())
            .padding(start = 0.dp, end = 0.dp, top = topInset + 8.dp, bottom = 8.dp),
    ) {
        ArtworkPicker(
            title = state.title,
            meta = meta,
            artworkHash = if (state.artworkRemoved) null else state.artworkHash,
            pendingArtwork = state.pendingArtwork,
            onPicked = actions.onArtworkPicked,
            onRemove = actions.onRemoveArtwork,
            showRemove = state.pendingArtwork != null ||
                (!state.artworkRemoved && state.artworkHash != null),
        )
        state.artworkError?.let { error ->
            Text(
                text = tagErrorMessage(error),
                style = MaterialTheme.typography.bodySmall,
                color = colors.loss,
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("tag-artwork-error"),
            )
        }

        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionHeader(title = stringResource(R.string.tag_section_track))
            TagFieldRow(
                label = stringResource(R.string.tag_field_title),
                value = state.title,
                onValueChange = { actions.onFieldChanged(TagField.Title, it) },
                testTag = "tag-field-title",
            )
            TagFieldRow(
                label = stringResource(R.string.tag_field_artist),
                value = state.artist,
                onValueChange = { actions.onFieldChanged(TagField.Artist, it) },
                testTag = "tag-field-artist",
            )
            TagFieldRow(
                label = stringResource(R.string.tag_field_album),
                value = state.album,
                onValueChange = { actions.onFieldChanged(TagField.Album, it) },
                testTag = "tag-field-album",
            )
            TagFieldRow(
                label = stringResource(R.string.tag_field_album_artist),
                value = state.albumArtist,
                onValueChange = { actions.onFieldChanged(TagField.AlbumArtist, it) },
                testTag = "tag-field-album-artist",
            )

            SectionHeader(title = stringResource(R.string.tag_section_release))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TagFieldRow(
                    label = stringResource(R.string.tag_field_year),
                    value = state.year,
                    onValueChange = { actions.onFieldChanged(TagField.Year, it) },
                    testTag = "tag-field-year",
                    modifier = Modifier.weight(1f),
                    keyboardType = KeyboardType.Number,
                )
                TagFieldRow(
                    label = stringResource(R.string.tag_field_track_no),
                    value = state.trackNo,
                    onValueChange = { actions.onFieldChanged(TagField.TrackNo, it) },
                    testTag = "tag-field-track",
                    modifier = Modifier.weight(1f),
                    keyboardType = KeyboardType.Number,
                )
                TagFieldRow(
                    label = stringResource(R.string.tag_field_disc_no),
                    value = state.discNo,
                    onValueChange = { actions.onFieldChanged(TagField.DiscNo, it) },
                    testTag = "tag-field-disc",
                    modifier = Modifier.weight(1f),
                    keyboardType = KeyboardType.Number,
                )
            }
            TagFieldRow(
                label = stringResource(R.string.tag_field_genre),
                value = state.genre,
                onValueChange = { actions.onFieldChanged(TagField.Genre, it) },
                testTag = "tag-field-genre",
            )
            TagFieldRow(
                label = stringResource(R.string.tag_field_composer),
                value = state.composer,
                onValueChange = { actions.onFieldChanged(TagField.Composer, it) },
                testTag = "tag-field-composer",
            )
            TagFieldRow(
                label = stringResource(R.string.tag_field_comment),
                value = state.comment,
                onValueChange = { actions.onFieldChanged(TagField.Comment, it) },
                testTag = "tag-field-comment",
                imeAction = ImeAction.Done,
            )
        }
    }
}

@Composable
private fun BottomActions(
    state: TagEditorUiState,
    actions: TagEditorActions,
    onBack: () -> Unit,
) {
    val colors = LocalLetheColors.current

    Column(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            state.error?.let { error ->
                Text(
                    text = tagErrorMessage(error),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.loss,
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .testTag("tag-error"),
                )
            }
            OutlinedButton(
                onClick = actions.writeToFile,
                enabled = !state.saving,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .height(48.dp)
                    .testTag("tag-write-file"),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, colors.outlineVariant),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = letheTintColor(),
                    contentColor = colors.primary,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                Text(
                    text = stringResource(R.string.tag_write_file),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = actions.save,
                    enabled = state.dirty && !state.saving,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("tag-save"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) {
                    if (state.saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = colors.onPrimary,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.tag_save),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                TextButton(
                    onClick = onBack,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("tag-cancel"),
                ) {
                    Text(
                        text = stringResource(R.string.tag_cancel),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primary,
                    )
                }
            }
        }
    }
}

@Composable
internal fun tagErrorMessage(error: TagEditorError): String = stringResource(
    when (error) {
        TagEditorError.ArtworkType -> R.string.tag_artwork_error_type
        TagEditorError.ArtworkRead -> R.string.tag_artwork_error_read
        TagEditorError.InvalidYear -> R.string.tag_error_year
        TagEditorError.InvalidNumber -> R.string.tag_error_number
        TagEditorError.SaveFailed -> R.string.tag_save_failed
        TagEditorError.WriteFailed -> R.string.tag_write_failed
    },
)
