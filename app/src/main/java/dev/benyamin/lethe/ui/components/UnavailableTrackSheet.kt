package dev.benyamin.lethe.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.letheSheetColor

/**
 * Explains why playback skipped a track. With a configured server the user can
 * ask for the file again; a device-only library offers removal instead, since
 * the original bytes are gone and there is nowhere to fetch them from.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnavailableTrackSheet(
    title: String,
    canDownload: Boolean,
    onDownload: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLetheColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val displayTitle = title.ifBlank { stringResource(R.string.unavailable_fallback_title) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = letheSheetColor(),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = Modifier.testTag("unavailable-sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.unavailable_heading),
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
            )
            Text(
                text = stringResource(R.string.unavailable_body, displayTitle),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textBody,
            )
            Text(
                text = stringResource(R.string.unavailable_reason),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("unavailable-dismiss"),
                ) {
                    Text(stringResource(R.string.unavailable_dismiss))
                }
                if (canDownload) {
                    Button(
                        onClick = onDownload,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("unavailable-download"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary,
                        ),
                    ) {
                        Text(stringResource(R.string.unavailable_download))
                    }
                } else {
                    OutlinedButton(
                        onClick = onRemove,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("unavailable-remove"),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, colors.loss),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = colors.loss,
                        ),
                    ) {
                        Text(stringResource(R.string.unavailable_remove))
                    }
                }
            }
        }
    }
}
