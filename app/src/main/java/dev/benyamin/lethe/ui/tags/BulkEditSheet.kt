package dev.benyamin.lethe.ui.tags

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.tags.BulkField
import dev.benyamin.lethe.data.tags.TagPatch
import dev.benyamin.lethe.data.tags.buildBulkPatch
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import java.util.Locale

/**
 * Sheet for editing several tracks at once. Only switched-on fields are sent;
 * every other tag stays exactly as it is on each track.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BulkEditSheet(
    trackCount: Int,
    busy: Boolean,
    error: BulkEditError?,
    onApply: (TagPatch) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLetheColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val enabled = remember { mutableStateMapOf<BulkField, Boolean>() }
    val values = remember { mutableStateMapOf<BulkField, String>() }
    var invalidYear by remember { mutableStateOf(false) }
    val fieldCount = BulkField.entries.count { field -> enabled[field] == true }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface4,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = Modifier.testTag("bulk-sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = pluralStringResource(
                        R.plurals.bulk_edit_title,
                        trackCount,
                        formatCount(trackCount),
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("bulk-close"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.bulk_close),
                        tint = colors.onSurface,
                    )
                }
            }

            Text(
                text = stringResource(R.string.bulk_hint),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.padding(bottom = 8.dp),
            )

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BulkField.entries.forEach { field ->
                    BulkFieldEditor(
                        field = field,
                        enabled = enabled[field] == true,
                        value = values[field].orEmpty(),
                        onToggle = { on ->
                            enabled[field] = on
                            invalidYear = false
                        },
                        onValueChange = { value ->
                            values[field] = value
                            invalidYear = false
                        },
                    )
                }
            }

            Text(
                text = pluralStringResource(
                    R.plurals.bulk_track_count,
                    trackCount,
                    formatCount(trackCount),
                ) + " · " + pluralStringResource(
                    R.plurals.bulk_field_count,
                    fieldCount,
                    fieldCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .testTag("bulk-summary"),
            )

            val message = when {
                invalidYear -> stringResource(R.string.tag_error_year)
                error == BulkEditError.ApplyFailed -> stringResource(R.string.bulk_apply_failed)
                else -> null
            }
            if (message != null) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.loss,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .testTag("bulk-error"),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = {
                        val selected = BulkField.entries
                            .filter { field -> enabled[field] == true }
                            .associateWith { field -> values[field].orEmpty() }
                        buildBulkPatch(selected).fold(
                            onSuccess = onApply,
                            onFailure = { invalidYear = true },
                        )
                    },
                    enabled = fieldCount > 0 && !busy,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("bulk-apply"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = colors.onPrimary,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(
                            text = pluralStringResource(
                                R.plurals.bulk_apply,
                                trackCount,
                                formatCount(trackCount),
                            ),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !busy,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("bulk-cancel"),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colors.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = colors.surface2,
                        contentColor = colors.onSurface,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.tag_cancel),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

/** Confirms the device-only delete before rows and mirrored files are removed. */
@Composable
fun DeleteTracksDialog(
    trackCount: Int,
    busy: Boolean,
    error: BulkEditError?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLetheColors.current

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("delete-dialog"),
        containerColor = colors.surface4,
        titleContentColor = colors.onSurface,
        textContentColor = colors.textBody,
        title = {
            Text(
                text = pluralStringResource(
                    R.plurals.delete_tracks_title,
                    trackCount,
                    formatCount(trackCount),
                ),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.delete_tracks_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (error == BulkEditError.DeleteFailed) {
                    Text(
                        text = stringResource(R.string.delete_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.loss,
                        modifier = Modifier.testTag("delete-error"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !busy,
                modifier = Modifier.testTag("delete-confirm"),
            ) {
                Text(
                    text = stringResource(R.string.selection_delete),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.loss,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !busy,
                modifier = Modifier.testTag("delete-cancel"),
            ) {
                Text(
                    text = stringResource(R.string.tag_cancel),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primary,
                )
            }
        },
    )
}

@Composable
private fun BulkFieldEditor(
    field: BulkField,
    enabled: Boolean,
    value: String,
    onToggle: (Boolean) -> Unit,
    onValueChange: (String) -> Unit,
) {
    val colors = LocalLetheColors.current
    val label = stringResource(field.labelRes())
    val changeDescription = stringResource(R.string.bulk_change_field, label)
    val tag = field.name.lowercase(Locale.ROOT)
    val shape = RoundedCornerShape(8.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface2)
            .border(1.dp, colors.outlineVariant, shape)
            .padding(horizontal = 10.dp, vertical = 2.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                modifier = Modifier
                    .semantics { contentDescription = changeDescription }
                    .testTag("bulk-toggle-$tag"),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.onPrimary,
                    checkedTrackColor = colors.primary,
                    uncheckedThumbColor = colors.outline,
                    uncheckedTrackColor = colors.surface5,
                    uncheckedBorderColor = colors.outline,
                ),
            )
        }
        if (enabled) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(bottom = 4.dp)
                    .testTag("bulk-field-$tag"),
                textStyle = MaterialTheme.typography.bodyLarge,
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (field == BulkField.Year) {
                        KeyboardType.Number
                    } else {
                        KeyboardType.Text
                    },
                    imeAction = if (field == BulkField.Year) ImeAction.Done else ImeAction.Next,
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.surface1,
                    unfocusedContainerColor = colors.surface1,
                    focusedBorderColor = colors.primary,
                    unfocusedBorderColor = colors.outlineVariant,
                    cursorColor = colors.primary,
                    focusedTextColor = colors.onSurface,
                    unfocusedTextColor = colors.onSurface,
                ),
            )
        }
    }
}

private fun BulkField.labelRes(): Int = when (this) {
    BulkField.Title -> R.string.tag_field_title
    BulkField.Artist -> R.string.tag_field_artist
    BulkField.Album -> R.string.tag_field_album
    BulkField.AlbumArtist -> R.string.tag_field_album_artist
    BulkField.Genre -> R.string.tag_field_genre
    BulkField.Year -> R.string.tag_field_year
}
