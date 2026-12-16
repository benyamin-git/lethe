package dev.benyamin.lethe.ui.playlist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.letheSheetColor
import dev.benyamin.lethe.ui.theme.letheTextFieldColors

/** Creates a playlist or edits its name and description. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistEditSheet(
    title: String,
    initialName: String,
    initialDescription: String,
    onSave: (name: String, description: String) -> Unit,
    onDismiss: () -> Unit,
    error: Boolean = false,
) {
    val colors = LocalLetheColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by rememberSaveable(initialName) { mutableStateOf(initialName) }
    var description by rememberSaveable(initialDescription) { mutableStateOf(initialDescription) }
    val canSave = name.isNotBlank()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = letheSheetColor(),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = Modifier.testTag("playlist-sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            OutlinedTextField(
                value = name,
                onValueChange = { value -> name = value },
                label = { Text(stringResource(R.string.playlist_name)) },
                singleLine = true,
                colors = letheTextFieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("playlist-name"),
            )
            OutlinedTextField(
                value = description,
                onValueChange = { value -> description = value },
                label = { Text(stringResource(R.string.playlist_description)) },
                minLines = 2,
                maxLines = 4,
                colors = letheTextFieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("playlist-description"),
            )
            if (error) {
                Text(
                    text = stringResource(R.string.playlist_add_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.loss,
                    modifier = Modifier.testTag("playlist-edit-error"),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("playlist-cancel"),
                ) {
                    Text(stringResource(R.string.playlist_cancel))
                }
                Button(
                    onClick = { onSave(name.trim(), description.trim()) },
                    enabled = canSave,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("playlist-save"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                ) {
                    Text(stringResource(R.string.playlist_save))
                }
            }
        }
    }
}
