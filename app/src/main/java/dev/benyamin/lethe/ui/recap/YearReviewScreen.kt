package dev.benyamin.lethe.ui.recap

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import java.io.File
import dev.benyamin.lethe.ui.components.ChromeScreen

@Composable
fun YearReviewScreen(
    state: RecapUiState,
    shareFile: File?,
    onShareHandled: () -> Unit,
    actions: RecapActions,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = LocalLetheColors.current
    val pages = state.recap?.pages.orEmpty()
    val pagerState = rememberPagerState(pageCount = { pages.size })

    LaunchedEffect(shareFile) {
        if (shareFile != null) {
            shareRecap(context, shareFile)
            onShareHandled()
        }
    }

    ChromeScreen(
        chrome = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = actions.close,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("recap-close"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.recap_close),
                        tint = colors.onSurface,
                    )
                }
                Text(
                    text = (state.recap?.year ?: state.year).toString(),
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
                IconButton(
                    onClick = {
                        pages.getOrNull(pagerState.currentPage)?.let(actions.share)
                    },
                    enabled = pages.isNotEmpty(),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("recap-share"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_share),
                        contentDescription = stringResource(R.string.recap_share),
                        tint = if (pages.isNotEmpty()) colors.onSurface else colors.textSecondary,
                    )
                }
            }
            HorizontalDivider(color = colors.primaryLine)
        },
        modifier = modifier
            .fillMaxSize()
            .testTag("recap-screen"),
    ) { topInset ->
        when {
            state.loading -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topInset),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = colors.primary)
            }
            state.recap == null -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topInset)
                    .padding(horizontal = 16.dp),
            ) {
                EmptyState(
                    title = stringResource(R.string.recap_empty_year, state.year),
                    body = stringResource(R.string.recap_empty_body, state.year),
                )
            }
            else -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("recap-pager"),
                    ) { index ->
                        RecapPageContent(
                            page = pages[index],
                            onPlay = actions.playSong,
                            onShare = { actions.share(pages[index]) },
                            modifier = Modifier.testTag("recap-page-$index"),
                            topInset = topInset + 24.dp,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = topInset),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        StoryDots(pageCount = pages.size, current = pagerState.currentPage)
                    }
                }
            }
        }
    }
}

@Composable
private fun StoryDots(pageCount: Int, current: Int) {
    val colors = LocalLetheColors.current

    Row(
        modifier = Modifier
            .widthIn(max = STORY_MAX_WIDTH)
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("recap-dots"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(pageCount) { index ->
            val active = index == current
            val label = stringResource(R.string.recap_page_of, index + 1, pageCount)
            Box(
                modifier = Modifier
                    .height(8.dp)
                    .width(if (active) 28.dp else 8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (active) colors.primary else colors.outlineVariant)
                    .testTag("recap-dot-$index")
                    .semantics {
                        contentDescription = label
                        selected = active
                    },
            )
        }
    }
}

private fun shareRecap(context: Context, file: File) {
    val send = RecapShare.intent(context, file)
    context.startActivity(
        Intent.createChooser(send, context.getString(R.string.recap_share_chooser)),
    )
}
