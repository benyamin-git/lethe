package dev.benyamin.lethe.ui.recap

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.recap.RecapAlbum
import dev.benyamin.lethe.data.recap.RecapArtist
import dev.benyamin.lethe.data.recap.RecapPage
import dev.benyamin.lethe.data.recap.RecapSong
import dev.benyamin.lethe.ui.components.Button
import dev.benyamin.lethe.ui.components.Artwork
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.components.formatTotalDuration
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import java.util.Locale

@Composable
fun RecapPageContent(
    page: RecapPage,
    onPlay: (String) -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
    topInset: Dp = 0.dp,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = STORY_MAX_WIDTH)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = topInset),
            ) {
                when (page) {
                    is RecapPage.TotalTime -> TotalTimePage(page, onPlay)
                    is RecapPage.TopArtist -> TopArtistPage(page.artist)
                    is RecapPage.TopSong -> TopSongPage(page.song, onPlay)
                    is RecapPage.TopAlbum -> TopAlbumPage(page.album)
                    is RecapPage.StreakAndSummary -> StreakPage(page)
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onShare,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("recap-share-button"),
                shape = RoundedCornerShape(8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_share),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.recap_share))
            }
        }
    }
}

@Composable
private fun TotalTimePage(page: RecapPage.TotalTime, onPlay: (String) -> Unit) {
    val colors = LocalLetheColors.current
    val minutes = formatCount((page.listeningMs.coerceAtLeast(0L) / 60_000L).toInt())

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StoryLabel(stringResource(R.string.recap_year_in_music))
        Text(
            text = minutes,
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = 56.sp,
                lineHeight = 60.sp,
            ),
            color = colors.primary,
            modifier = Modifier.testTag("recap-total-time"),
        )
        Text(
            text = stringResource(R.string.recap_minutes_listened),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurface,
        )
        HorizontalDivider(color = colors.primaryLine)
        page.topArtist?.let { artist ->
            RecapStoryRow(
                label = stringResource(R.string.recap_top_artist),
                title = artist.name,
                meta = "${playCount(artist.plays)} · ${formatTotalDuration(artist.listeningMs)}",
                artworkHash = artist.artworkHash,
                artworkTitle = artist.name,
                artworkArtist = artist.name,
                coverSize = 72.dp,
            )
        }
        page.topSong?.let { song ->
            RecapStoryRow(
                label = stringResource(R.string.recap_top_song),
                title = song.title,
                meta = playCount(song.plays),
                artworkHash = song.artworkHash,
                artworkTitle = song.title,
                artworkArtist = song.artist,
                coverSize = 48.dp,
                onPlay = song.trackId?.let { trackId -> { onPlay(trackId) } },
            )
        }
        page.topAlbum?.let { album ->
            RecapStoryRow(
                label = stringResource(R.string.recap_top_album),
                title = album.title,
                meta = "${playCount(album.plays)} · ${album.artist}",
                artworkHash = album.artworkHash,
                artworkTitle = album.title,
                artworkArtist = album.artist,
                coverSize = 48.dp,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            StoryStat(
                label = stringResource(R.string.recap_longest_streak),
                value = streakDays(page.longestStreakDays),
            )
            StoryStat(
                label = stringResource(R.string.recap_artists),
                value = formatCount(page.artists),
                alignEnd = true,
            )
        }
        HorizontalDivider(color = colors.primaryLine)
        Text(
            text = stringResource(
                R.string.recap_prose,
                formatCount(page.artists),
                formatCount(page.albums),
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
        )
    }
}

@Composable
private fun TopArtistPage(artist: RecapArtist) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        StoryLabel(stringResource(R.string.recap_top_artist))
        Artwork(
            artworkHash = artist.artworkHash,
            title = artist.name,
            artist = artist.name,
            modifier = Modifier.size(220.dp),
            shape = RoundedCornerShape(20.dp),
            tileColor = LocalLetheColors.current.background,
            borderColor = LocalLetheColors.current.primaryLine,
        )
        Text(
            text = artist.name,
            style = MaterialTheme.typography.headlineMedium,
            color = LocalLetheColors.current.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "${playCount(artist.plays)} · ${formatTotalDuration(artist.listeningMs)}",
            style = MaterialTheme.typography.bodyMedium,
            color = LocalLetheColors.current.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun TopSongPage(song: RecapSong, onPlay: (String) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        StoryLabel(stringResource(R.string.recap_top_song))
        Artwork(
            artworkHash = song.artworkHash,
            title = song.title,
            artist = song.artist,
            modifier = Modifier.size(200.dp),
            shape = RoundedCornerShape(20.dp),
            tileColor = LocalLetheColors.current.background,
            borderColor = LocalLetheColors.current.primaryLine,
        )
        Text(
            text = song.title,
            style = MaterialTheme.typography.headlineMedium,
            color = LocalLetheColors.current.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = song.artist,
            style = MaterialTheme.typography.titleMedium,
            color = LocalLetheColors.current.textSecondary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = playCount(song.plays),
            style = MaterialTheme.typography.bodySmall,
            color = LocalLetheColors.current.textSecondary,
        )
        if (song.trackId != null) {
            Button(
                onClick = { onPlay(song.trackId) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("recap-play"),
                shape = RoundedCornerShape(8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_play),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.recap_play))
            }
        }
    }
}

@Composable
private fun TopAlbumPage(album: RecapAlbum) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        StoryLabel(stringResource(R.string.recap_top_album))
        Artwork(
            artworkHash = album.artworkHash,
            title = album.title,
            artist = album.artist,
            modifier = Modifier.size(220.dp),
            shape = RoundedCornerShape(20.dp),
            tileColor = LocalLetheColors.current.background,
            borderColor = LocalLetheColors.current.primaryLine,
        )
        Text(
            text = album.title,
            style = MaterialTheme.typography.headlineMedium,
            color = LocalLetheColors.current.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = album.artist,
            style = MaterialTheme.typography.titleMedium,
            color = LocalLetheColors.current.textSecondary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = playCount(album.plays),
            style = MaterialTheme.typography.bodySmall,
            color = LocalLetheColors.current.textSecondary,
        )
    }
}

@Composable
private fun StreakPage(page: RecapPage.StreakAndSummary) {
    val colors = LocalLetheColors.current

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        StoryLabel(stringResource(R.string.recap_longest_streak))
        Text(
            text = streakDays(page.longestStreakDays),
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = 56.sp,
                lineHeight = 60.sp,
            ),
            color = colors.primary,
            modifier = Modifier.testTag("recap-streak"),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            StoryStat(
                label = stringResource(R.string.recap_artists),
                value = formatCount(page.artists),
            )
            StoryStat(
                label = stringResource(R.string.recap_albums),
                value = formatCount(page.albums),
                alignEnd = true,
            )
        }
        HorizontalDivider(color = colors.primaryLine)
        Text(
            text = stringResource(
                R.string.recap_prose,
                formatCount(page.artists),
                formatCount(page.albums),
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
        )
        Text(
            text = stringResource(R.string.recap_kept_on_device),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun RecapStoryRow(
    label: String,
    title: String,
    meta: String,
    artworkHash: String?,
    artworkTitle: String,
    artworkArtist: String,
    coverSize: Dp,
    onPlay: (() -> Unit)? = null,
) {
    val colors = LocalLetheColors.current

    Row(verticalAlignment = Alignment.CenterVertically) {
        Artwork(
            artworkHash = artworkHash,
            title = artworkTitle,
            artist = artworkArtist,
            modifier = Modifier.size(coverSize),
            shape = RoundedCornerShape(12.dp),
            tileColor = colors.background,
            borderColor = colors.primaryLine,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            StoryLabel(label)
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onPlay != null) {
            IconButton(onClick = onPlay, modifier = Modifier.testTag("recap-play")) {
                Icon(
                    painter = painterResource(R.drawable.ic_play),
                    contentDescription = stringResource(R.string.recap_play_song, title),
                    tint = colors.onSurface,
                )
            }
        }
    }
}

@Composable
private fun StoryLabel(text: String) {
    Text(
        text = text.uppercase(Locale.ROOT),
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.14.em),
        color = LocalLetheColors.current.textSecondary,
    )
}

@Composable
private fun StoryStat(label: String, value: String, alignEnd: Boolean = false) {
    val colors = LocalLetheColors.current

    Column(
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        StoryLabel(label)
        Text(
            text = value,
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = 40.sp,
                lineHeight = 44.sp,
            ),
            color = colors.primary,
        )
    }
}

@Composable
private fun playCount(plays: Int): String = pluralStringResource(
    R.plurals.library_play_count,
    plays,
    formatCount(plays),
)

@Composable
private fun streakDays(days: Int): String = pluralStringResource(
    R.plurals.stats_streak_days,
    days,
    formatCount(days),
)

internal val STORY_MAX_WIDTH = 620.dp
