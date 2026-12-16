package dev.benyamin.lethe.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.library.AlbumSummary
import dev.benyamin.lethe.ui.components.AlbumCard
import dev.benyamin.lethe.ui.components.EmptyState

@Composable
fun AlbumsTab(
    albums: List<AlbumSummary>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (albums.isEmpty()) {
        EmptyState(
            title = stringResource(R.string.library_empty_albums),
            modifier = modifier
                .fillMaxSize()
                .padding(top = LocalLibraryChromeInset.current),
        )
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = modifier
            .fillMaxSize()
            .testTag("library-albums"),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = LocalLibraryChromeInset.current + 16.dp,
            bottom = 16.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(albums, key = { it.key }) { album ->
            AlbumCard(album = album, onClick = { onOpen(album.key) })
        }
    }
}
