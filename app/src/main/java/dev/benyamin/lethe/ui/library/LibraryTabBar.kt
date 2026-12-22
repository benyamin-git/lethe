package dev.benyamin.lethe.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.navigation.LibraryTab
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import java.util.Locale

@Composable
fun LibraryTabBar(
    selected: LibraryTab,
    onSelect: (LibraryTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LibraryTab.entries.forEach { tab ->
            val isSelected = tab == selected
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        onClick = { onSelect(tab) },
                    )
                    .testTag("library-tab-${tab.name.lowercase(Locale.ROOT)}"),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isSelected) colors.primary else Color.Transparent)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(tab.labelRes()),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) colors.onPrimary else colors.textSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryTab.labelRes(): Int = when (this) {
    LibraryTab.Home -> R.string.library_tab_home
    LibraryTab.Songs -> R.string.library_tab_songs
    LibraryTab.Favourites -> R.string.library_tab_favourites
    LibraryTab.Albums -> R.string.library_tab_albums
    LibraryTab.Artists -> R.string.library_tab_artists
    LibraryTab.Genres -> R.string.library_tab_genres
    LibraryTab.Playlists -> R.string.library_tab_playlists
    LibraryTab.Folders -> R.string.library_tab_folders
    LibraryTab.Server -> R.string.library_tab_server
}
