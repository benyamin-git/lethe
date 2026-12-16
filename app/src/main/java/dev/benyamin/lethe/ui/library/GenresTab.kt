package dev.benyamin.lethe.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.GenreSummary
import dev.benyamin.lethe.ui.components.CountChip
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.theme.LocalLetheColors

@Composable
fun GenresTab(
    genres: List<GenreSummary>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (genres.isEmpty()) {
        EmptyState(
            title = stringResource(R.string.library_empty_genres),
            modifier = modifier
                .fillMaxSize()
                .padding(top = LocalLibraryChromeInset.current),
        )
        return
    }

    val colors = LocalLetheColors.current

    ListPanel(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("library-genres"),
            contentPadding = PaddingValues(
                top = LocalLibraryChromeInset.current + 4.dp,
                bottom = 4.dp,
            ),
        ) {
            itemsIndexed(genres, key = { _, genre -> genre.name }) { index, genre ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(role = Role.Button) { onOpen(genre.name) }
                        .testTag("genre-row-${genre.name}")
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = genre.name,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    CountChip(
                        text = pluralStringResource(
                            R.plurals.library_song_count,
                            genre.trackCount,
                            formatCount(genre.trackCount),
                        ),
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
                if (index < genres.lastIndex) {
                    HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
                }
            }
        }
    }
}
