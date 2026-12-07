package dev.benyamin.lethe.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.data.stats.HeatmapCell
import dev.benyamin.lethe.data.stats.StatsSummary
import dev.benyamin.lethe.data.stats.TopGenre
import dev.benyamin.lethe.ui.components.Artwork
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.components.formatCount
import dev.benyamin.lethe.ui.components.formatListeningMinutes
import dev.benyamin.lethe.ui.components.formatTotalDuration
import dev.benyamin.lethe.ui.theme.LetheColors
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import java.time.format.TextStyle
import kotlin.math.roundToInt

data class StatsRankItem(
    val name: String,
    val plays: Int,
    val listeningMs: Long,
    val artworkHash: String?,
)

@Composable
fun StatsSummaryPanel(
    summary: StatsSummary,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.primarySurface)
            .border(1.dp, colors.primaryLine, shape)
            .padding(16.dp)
            .testTag("stats-summary"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = colors.textSecondary,
            )
            Text(
                text = formatListeningMinutes(summary.listeningMs),
                style = MaterialTheme.typography.headlineMedium,
                color = colors.primary,
                modifier = Modifier.testTag("stats-listening-time"),
            )
            Text(
                text = stringResource(
                    R.string.stats_summary_meta,
                    formatCount(summary.plays),
                    formatCount(summary.artists),
                    formatCount(summary.albums),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textBody,
            )
        }
        ComparisonChip(summary)
    }
}

@Composable
private fun ComparisonChip(summary: StatsSummary) {
    val colors = LocalLetheColors.current
    val percent = summary.comparisonPercent?.roundToInt()
    val text: String
    val color: Color
    when {
        !summary.hasEnoughComparisonData || percent == null -> {
            text = stringResource(R.string.stats_comparison_none)
            color = colors.textSecondary
        }
        percent > 0 -> {
            text = stringResource(R.string.stats_comparison_up, percent)
            color = colors.profit
        }
        percent < 0 -> {
            text = stringResource(R.string.stats_comparison_down, -percent)
            color = colors.loss
        }
        else -> {
            text = stringResource(R.string.stats_comparison_flat)
            color = colors.primary
        }
    }
    val shape = RoundedCornerShape(999.dp)

    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = Modifier
            .clip(shape)
            .background(colors.surface1)
            .border(1.dp, colors.outlineVariant, shape)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("stats-comparison"),
    )
}

@Composable
fun StatsGrid(summary: StatsSummary, modifier: Modifier = Modifier) {
    val colors = LocalLetheColors.current
    val streak = pluralStringResource(
        R.plurals.stats_streak_days,
        summary.currentStreakDays,
        formatCount(summary.currentStreakDays),
    )

    ListPanel(modifier = modifier.fillMaxWidth()) {
        Column {
            Row {
                StatCell(
                    label = stringResource(R.string.stats_plays),
                    value = formatCount(summary.plays),
                    tag = "stats-stat-plays",
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(46.dp)
                        .background(colors.outlineSoft),
                )
                StatCell(
                    label = stringResource(R.string.stats_artists),
                    value = formatCount(summary.artists),
                    tag = "stats-stat-artists",
                    modifier = Modifier.weight(1f),
                )
            }
            HorizontalDivider(color = colors.outlineSoft, thickness = 1.dp)
            Row {
                StatCell(
                    label = stringResource(R.string.stats_albums),
                    value = formatCount(summary.albums),
                    tag = "stats-stat-albums",
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(46.dp)
                        .background(colors.outlineSoft),
                )
                StatCell(
                    label = stringResource(R.string.stats_streak),
                    value = streak,
                    tag = "stats-stat-streak",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun StatCell(
    label: String,
    value: String,
    tag: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    Column(
        modifier = modifier
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(tag),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = colors.onSurface,
        )
    }
}

@Composable
fun StatsRankRow(
    rank: Int,
    item: StatsRankItem,
    tag: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .testTag(tag)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = rank.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
            modifier = Modifier.width(24.dp),
        )
        Artwork(
            artworkHash = item.artworkHash,
            title = item.name,
            artist = "",
            modifier = Modifier.size(40.dp),
            shape = RoundedCornerShape(8.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(
                    R.plurals.library_play_count,
                    item.plays,
                    formatCount(item.plays),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
        Text(
            text = formatTotalDuration(item.listeningMs),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

@Composable
fun StatsGenreBars(genres: List<TopGenre>, modifier: Modifier = Modifier) {
    val colors = LocalLetheColors.current
    val total = genres.sumOf { genre -> genre.listeningMs }
    val barShape = RoundedCornerShape(999.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        genres.take(INLINE_LIMIT).forEach { genre ->
            val fraction = if (total > 0L) {
                (genre.listeningMs.toDouble() / total).toFloat().coerceIn(0f, 1f)
            } else {
                0f
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = genre.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                    )
                    Text(
                        text = "${(fraction * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(barShape)
                        .background(colors.surface3),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .background(colors.primary),
                    )
                }
            }
        }
    }
}

@Composable
fun StatsHeatmap(cells: List<HeatmapCell>, modifier: Modifier = Modifier) {
    val colors = LocalLetheColors.current
    val locale = LocalConfiguration.current.locales[0]
    val max = cells.maxOfOrNull { cell -> cell.listeningMs } ?: 0L
    val activeDay = cells.groupBy { cell -> cell.localDate.dayOfWeek }
        .mapValues { (_, dayCells) -> dayCells.sumOf { cell -> cell.listeningMs } }
        .maxByOrNull { (_, listening) -> listening }
        ?.takeIf { (_, listening) -> listening > 0L }
        ?.key

    ListPanel(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("stats-heatmap"),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                cells.chunked(DAYS_PER_WEEK).forEach { week ->
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        week.forEach { cell ->
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(heatColor(cell.listeningMs, max, colors)),
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (activeDay != null) {
                    Text(
                        text = stringResource(
                            R.string.stats_most_active,
                            activeDay.getDisplayName(TextStyle.FULL, locale) + "s",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                } else {
                    Box(modifier = Modifier)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.stats_less),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                    )
                    listOf(
                        colors.surface3,
                        colors.primarySurface,
                        colors.primaryLine,
                        colors.primary,
                    ).forEach { color ->
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(color),
                        )
                    }
                    Text(
                        text = stringResource(R.string.stats_more),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                    )
                }
            }
        }
    }
}

private fun heatColor(listeningMs: Long, max: Long, colors: LetheColors): Color {
    if (listeningMs <= 0L || max <= 0L) {
        return colors.surface3
    }
    return when {
        listeningMs * 3 <= max -> colors.primarySurface
        listeningMs * 3 <= max * 2 -> colors.primaryLine
        else -> colors.primary
    }
}

@Composable
fun StatsRecapCard(
    year: Int,
    summary: StatsSummary,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val minutes = formatListeningMinutes(summary.listeningMs)
        .removeSuffix(" min")

    ListPanel(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.stats_review_title, year),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                )
                Text(
                    text = stringResource(
                        R.string.stats_review_body,
                        minutes,
                        formatCount(summary.artists),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
            TextButton(
                onClick = onOpen,
                modifier = Modifier.testTag("stats-open-recap"),
            ) {
                Text(stringResource(R.string.stats_open_recap))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsTopListSheet(
    title: String,
    items: List<StatsRankItem>,
    onDismiss: () -> Unit,
) {
    val colors = LocalLetheColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface4,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = Modifier.testTag("stats-see-all-sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
            )
            Text(
                text = stringResource(
                    R.string.stats_see_all_count,
                    formatCount(items.size),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .testTag("stats-see-all-count"),
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .padding(top = 8.dp),
            ) {
                itemsIndexed(items) { index, item ->
                    StatsRankRow(
                        rank = index + 1,
                        item = item,
                        tag = "stats-sheet-row-$index",
                    )
                    if (index < items.lastIndex) {
                        HorizontalDivider(
                            color = colors.outlineSoft,
                            thickness = 1.dp,
                        )
                    }
                }
            }
        }
    }
}

private const val INLINE_LIMIT = 5
private const val DAYS_PER_WEEK = 7
