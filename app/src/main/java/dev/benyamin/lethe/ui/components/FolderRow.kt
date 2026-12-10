package dev.benyamin.lethe.ui.components

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.FolderSummary
import dev.benyamin.lethe.ui.theme.LocalLetheColors

@Composable
fun FolderRow(
    folder: FolderSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = LocalLetheColors.current
    val isSelected = selected

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .combinedClickable(
                role = if (isSelected == null) Role.Button else Role.Checkbox,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .then(
                if (isSelected == null) {
                    Modifier
                } else {
                    Modifier.semantics { this.selected = isSelected }
                },
            )
            .testTag("folder-row-${folder.path}")
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected != null) {
            SelectionCheckbox(
                selected = selected,
                modifier = Modifier.padding(end = 12.dp),
            )
        }
        Artwork(
            artworkHash = null,
            title = folder.displayName,
            artist = stringResource(R.string.library_tab_folders),
            modifier = Modifier.size(44.dp),
            shape = RoundedCornerShape(8.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = folder.displayName,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = folder.path,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        CountChip(
            text = pluralStringResource(
                R.plurals.library_song_count,
                folder.trackCount,
                formatCount(folder.trackCount),
            ),
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}
