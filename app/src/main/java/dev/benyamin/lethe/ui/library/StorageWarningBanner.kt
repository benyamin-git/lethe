package dev.benyamin.lethe.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.sync.MirrorStatus
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.util.FileSize

/**
 * Quiet reminder that the device cannot hold the rest of the server library.
 * Mirroring pauses until space is freed; dismissing only hides this card until
 * the pressure clears and returns.
 */
@Composable
fun StorageWarningBanner(
    status: MirrorStatus,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.warning.copy(alpha = 0.10f), shape)
            .border(1.dp, colors.warning.copy(alpha = 0.35f), shape)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("storage-warning-banner"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_sync),
            contentDescription = null,
            tint = colors.warning,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.storage_warning_title),
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
            )
            Text(
                text = stringResource(
                    R.string.storage_warning_body,
                    FileSize.format(status.shortfallBytes),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .size(32.dp)
                .testTag("storage-warning-dismiss"),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.storage_warning_dismiss),
                tint = colors.textSecondary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
