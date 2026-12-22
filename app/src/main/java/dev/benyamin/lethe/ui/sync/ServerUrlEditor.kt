package dev.benyamin.lethe.ui.sync

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import dev.benyamin.lethe.ui.components.LetheTextField
import dev.benyamin.lethe.ui.components.TextButton
import dev.benyamin.lethe.ui.components.LetheDropdownMenu
import dev.benyamin.lethe.ui.components.LetheAlertDialog
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.sync.normalizeServerUrl
import dev.benyamin.lethe.ui.theme.LocalLetheColors

/** Dialog for adding one server URL; the list itself stays reorderable. */
@Composable
fun ServerUrlEditor(
    onAdd: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }

    LetheAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sync_url_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.sync_url_dialog_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalLetheColors.current.textSecondary,
                )
                LetheTextField(
                    value = value,
                    onValueChange = {
                        value = it
                        invalid = false
                    },
                    label = stringResource(R.string.sync_url_field),
                    singleLine = true,
                    isError = invalid,
                    supportingText = if (invalid) {
                        {
                            Text(
                                text = stringResource(R.string.sync_url_invalid),
                                color = LocalLetheColors.current.error,
                            )
                        }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sync-url-field"),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val normalized = normalizeServerUrl(value)
                    if (normalized == null) {
                        invalid = true
                    } else {
                        onAdd(normalized)
                    }
                },
                modifier = Modifier.testTag("sync-url-add"),
            ) {
                Text(stringResource(R.string.sync_url_add_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.sync_cancel))
            }
        },
        modifier = Modifier.testTag("sync-url-dialog"),
    )
}

/** One row in the ordered URL list, with reorder and remove actions. */
@Composable
fun ServerUrlRow(
    entry: ServerUrlUi,
    index: Int,
    count: Int,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    showDivider: Boolean,
) {
    val colors = LocalLetheColors.current
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (showDivider) {
            HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 64.dp)
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_drag),
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.url,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (index == 0) {
                        stringResource(R.string.sync_url_preferred)
                    } else {
                        stringResource(R.string.sync_url_fallback)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
            if (entry.lastWorking) {
                Spacer(modifier = Modifier.width(8.dp))
                SyncChip(
                    text = stringResource(R.string.sync_url_active),
                    color = colors.profit,
                    modifier = Modifier.testTag("sync-url-active-$index"),
                )
            }
            IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier.testTag("sync-url-more-$index"),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_more),
                    contentDescription = stringResource(R.string.sync_url_more),
                    tint = colors.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            LetheDropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.sync_url_copy)) },
                    onClick = {
                        menuOpen = false
                        context.getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("server_url", entry.url))
                    },
                    modifier = Modifier.testTag("sync-url-copy-$index"),
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.sync_url_move_up)) },
                    enabled = index > 0,
                    onClick = {
                        menuOpen = false
                        onMoveUp()
                    },
                    modifier = Modifier.testTag("sync-url-move-up-$index"),
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.sync_url_move_down)) },
                    enabled = index < count - 1,
                    onClick = {
                        menuOpen = false
                        onMoveDown()
                    },
                    modifier = Modifier.testTag("sync-url-move-down-$index"),
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.sync_url_remove),
                            color = colors.error,
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onRemove()
                    },
                    modifier = Modifier.testTag("sync-url-remove-$index"),
                )
            }
        }
    }
}
