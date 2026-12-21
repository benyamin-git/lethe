package dev.benyamin.lethe.ui.conflicts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.sync.ConflictType
import dev.benyamin.lethe.data.sync.ConflictUi
import dev.benyamin.lethe.data.sync.FieldChoice
import dev.benyamin.lethe.ui.components.OutlinedButton
import dev.benyamin.lethe.ui.components.Button
import dev.benyamin.lethe.ui.components.ChromeScreen
import dev.benyamin.lethe.ui.components.DetailChromeBar
import dev.benyamin.lethe.ui.components.DetailHeaderContent
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.theme.LocalLetheColors

@Composable
fun ConflictDetailScreen(
    state: ConflictDetailUiState,
    actions: ConflictDetailActions,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val conflict = state.conflict

    LaunchedEffect(state.resolved) {
        if (state.resolved) {
            actions.back()
        }
    }

    val title = conflict?.title?.ifBlank {
        stringResource(
            when (conflict.type) {
                ConflictType.Track -> R.string.conflicts_deleted_track
                ConflictType.Playlist -> R.string.conflicts_deleted_playlist
            },
        )
    } ?: stringResource(R.string.conflicts_title)
    val subtitle = conflict?.let { current ->
        stringResource(
            when (current.type) {
                ConflictType.Track -> R.string.conflicts_track_type
                ConflictType.Playlist -> R.string.conflicts_playlist_type
            },
        )
    }

    ChromeScreen(
        chrome = {
            DetailChromeBar(
                onBack = actions.back,
                topLabel = stringResource(R.string.conflicts_title),
            )
        },
        modifier = modifier
            .fillMaxSize()
            .testTag("conflict-detail"),
    ) { topInset ->
        if (conflict == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topInset + 8.dp),
            ) {
                DetailHeaderContent(
                    title = title,
                    showArtwork = false,
                )
                if (state.loaded) {
                    Text(
                        text = stringResource(R.string.conflicts_error_missing),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("conflict-detail-list"),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = topInset + 8.dp,
                    bottom = 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "header") {
                    DetailHeaderContent(
                        title = title,
                        subtitle = subtitle,
                        showArtwork = false,
                        horizontalPadding = 0.dp,
                    )
                }
                item {
                    Text(
                    text = stringResource(R.string.conflicts_explanation),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            if (conflict.mineDeleted || conflict.serverDeleted) {
                item {
                    DeletionPanel(conflict, state, actions)
                }
            } else {
                if (conflict.fields.isNotEmpty()) {
                    item {
                        ListPanel(modifier = Modifier.fillMaxWidth()) {
                            Column {
                                conflict.fields.forEachIndexed { index, field ->
                                    ConflictFieldRow(
                                        field = field.field,
                                        mine = field.mine,
                                        server = field.server,
                                        selected = state.choices[field.field] ?: FieldChoice.Mine,
                                        onChoose = { choice ->
                                            actions.chooseField(field.field, choice)
                                        },
                                    )
                                    if (index < conflict.fields.lastIndex) {
                                        HorizontalDivider(
                                            color = colors.outlineSoft,
                                            thickness = 1.dp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                conflict.playlistOrder?.let { order ->
                    item {
                        PlaylistOrderChoice(
                            mine = order.mine,
                            server = order.server,
                            selected = state.orderChoice,
                            onChoose = actions.chooseOrder,
                        )
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = actions.applyChoices,
                            enabled = !state.busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("conflict-apply"),
                        ) {
                            if (state.busy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(stringResource(R.string.conflicts_apply))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = actions.keepMine,
                                enabled = !state.busy,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("conflict-keep-mine"),
                            ) {
                                Text(stringResource(R.string.conflicts_keep_mine))
                            }
                            OutlinedButton(
                                onClick = actions.keepServer,
                                enabled = !state.busy,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("conflict-keep-server"),
                            ) {
                                Text(stringResource(R.string.conflicts_keep_server))
                            }
                        }
                    }
                }
            }

            state.error?.let { error ->
                item {
                    Text(
                        text = error.message(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.error,
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .testTag("conflict-error"),
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun DeletionPanel(
    conflict: ConflictUi,
    state: ConflictDetailUiState,
    actions: ConflictDetailActions,
) {
    val colors = LocalLetheColors.current
    val body = if (conflict.mineDeleted) {
        stringResource(R.string.conflicts_deleted_here)
    } else {
        stringResource(R.string.conflicts_deleted_elsewhere)
    }
    val keepMineLabel = stringResource(
        if (conflict.type == ConflictType.Track) {
            R.string.conflicts_keep_my_edit
        } else {
            R.string.conflicts_keep_my_playlist
        },
    )

    ListPanel(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
            )
            if (conflict.mineDeleted) {
                Button(
                    onClick = actions.keepServer,
                    enabled = !state.busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("conflict-keep-server"),
                ) {
                    Text(stringResource(R.string.conflicts_server_version))
                }
            } else {
                Button(
                    onClick = actions.restore,
                    enabled = !state.busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("conflict-restore"),
                ) {
                    if (state.busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(keepMineLabel)
                }
            }
            OutlinedButton(
                onClick = actions.deleteEverywhere,
                enabled = !state.busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("conflict-delete"),
            ) {
                Text(
                    text = stringResource(R.string.conflicts_delete_everywhere),
                    color = colors.error,
                )
            }
        }
    }
}

@Composable
private fun ConflictFieldRow(
    field: String,
    mine: String?,
    server: String?,
    selected: FieldChoice,
    onChoose: (FieldChoice) -> Unit,
) {
    val colors = LocalLetheColors.current
    val none = stringResource(R.string.conflicts_none)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = fieldLabel(field),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
        )
        ChoiceRow(
            label = stringResource(R.string.conflicts_mine),
            value = mine?.let { value -> fieldValue(field, value) } ?: none,
            selected = selected == FieldChoice.Mine,
            onClick = { onChoose(FieldChoice.Mine) },
            modifier = Modifier.testTag("conflict-mine-$field"),
        )
        ChoiceRow(
            label = stringResource(R.string.conflicts_server),
            value = server?.let { value -> fieldValue(field, value) } ?: none,
            selected = selected == FieldChoice.Server,
            onClick = { onChoose(FieldChoice.Server) },
            modifier = Modifier.testTag("conflict-server-$field"),
        )
    }
}

@Composable
private fun fieldValue(field: String, value: String): String =
    if (field == "favourite") {
        stringResource(
            if (value == "true") {
                R.string.conflicts_value_yes
            } else {
                R.string.conflicts_value_no
            },
        )
    } else {
        value
    }

@Composable
private fun PlaylistOrderChoice(
    mine: List<String>,
    server: List<String>,
    selected: FieldChoice,
    onChoose: (FieldChoice) -> Unit,
) {
    val colors = LocalLetheColors.current
    val none = stringResource(R.string.conflicts_no_tracks)
    val deleted = stringResource(R.string.conflicts_deleted_track)

    ListPanel(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.conflicts_order),
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
            )
            ChoiceRow(
                label = stringResource(R.string.conflicts_mine),
                value = orderSummary(mine, none, deleted),
                selected = selected == FieldChoice.Mine,
                onClick = { onChoose(FieldChoice.Mine) },
                modifier = Modifier.testTag("conflict-order-mine"),
            )
            ChoiceRow(
                label = stringResource(R.string.conflicts_server),
                value = orderSummary(server, none, deleted),
                selected = selected == FieldChoice.Server,
                onClick = { onChoose(FieldChoice.Server) },
                modifier = Modifier.testTag("conflict-order-server"),
            )
        }
    }
}

private fun orderSummary(titles: List<String>, none: String, deleted: String): String {
    if (titles.isEmpty()) {
        return none
    }
    return titles.joinToString(" · ") { title -> title.ifBlank { deleted } }
}

@Composable
private fun ChoiceRow(
    label: String,
    value: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.primarySurface else colors.surface1)
            .border(
                width = 1.dp,
                color = if (selected) colors.primary else colors.outlineVariant,
                shape = RoundedCornerShape(10.dp),
            )
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp)
                .border(
                    width = 1.5.dp,
                    color = if (selected) colors.primary else colors.outlineVariant,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(colors.primary, CircleShape),
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun fieldLabel(field: String): String = stringResource(
    when (field) {
        "title" -> R.string.conflicts_field_title
        "artist" -> R.string.conflicts_field_artist
        "album" -> R.string.conflicts_field_album
        "albumArtist" -> R.string.conflicts_field_album_artist
        "year" -> R.string.conflicts_field_year
        "trackNo" -> R.string.conflicts_field_track
        "discNo" -> R.string.conflicts_field_disc
        "genre" -> R.string.conflicts_field_genre
        "composer" -> R.string.conflicts_field_composer
        "comment" -> R.string.conflicts_field_comment
        "artworkHash" -> R.string.conflicts_field_artwork
        "favourite" -> R.string.conflicts_field_favourite
        "blobHash" -> R.string.conflicts_field_audio
        "name" -> R.string.conflicts_field_name
        "description" -> R.string.conflicts_field_description
        else -> R.string.conflicts_field_title
    },
)

@Composable
private fun ConflictDetailError.message(): String = stringResource(
    when (this) {
        ConflictDetailError.Missing -> R.string.conflicts_error_missing
        ConflictDetailError.AlreadyChanged -> R.string.conflicts_error_changed
        ConflictDetailError.Offline -> R.string.conflicts_error_offline
        ConflictDetailError.TokenRejected -> R.string.conflicts_error_token
        ConflictDetailError.Server -> R.string.conflicts_error_server
        ConflictDetailError.Unknown -> R.string.conflicts_error_unknown
    },
)
