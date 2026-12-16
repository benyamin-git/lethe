package dev.benyamin.lethe.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.DeleteScope
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.letheSheetColor

@Composable
fun DeleteTracksDialog(
    trackCount: Int,
    playlistCount: Int,
    deviceAvailable: Boolean,
    busy: Boolean,
    error: Boolean,
    onConfirm: (DeleteScope) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLetheColors.current

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("delete-dialog"),
        containerColor = letheSheetColor(),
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
                    text = stringResource(R.string.delete_scope_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (playlistCount > 0) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.delete_playlist_impact,
                            playlistCount,
                            formatCount(playlistCount),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text(
                    text = stringResource(R.string.delete_everywhere_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
                if (!deviceAvailable) {
                    Text(
                        text = stringResource(R.string.delete_device_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
                if (error) {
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
            Column(horizontalAlignment = Alignment.End) {
                TextButton(
                    onClick = { onConfirm(DeleteScope.Everywhere) },
                    enabled = !busy,
                    modifier = Modifier.testTag("delete-everywhere"),
                ) {
                    Text(
                        text = stringResource(R.string.delete_everywhere_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.loss,
                    )
                }
                if (deviceAvailable) {
                    TextButton(
                        onClick = { onConfirm(DeleteScope.Device) },
                        enabled = !busy,
                        modifier = Modifier.testTag("delete-device"),
                    ) {
                        Text(
                            text = stringResource(R.string.delete_device_action),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.primary,
                        )
                    }
                }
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
