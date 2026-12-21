package dev.benyamin.lethe.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.benyamin.lethe.R
import dev.benyamin.lethe.ui.components.EmptyState
import dev.benyamin.lethe.ui.components.ListPanel
import dev.benyamin.lethe.ui.components.SectionHeader
import dev.benyamin.lethe.ui.theme.controlOutlineColor
import dev.benyamin.lethe.ui.theme.LocalLetheColors
import dev.benyamin.lethe.ui.theme.letheFieldColor
import dev.benyamin.lethe.ui.components.ChromeScreen

@Composable
fun SearchScreen(
    state: SearchUiState,
    actions: SearchActions,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LocalLetheColors.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    var focusRequested by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!focusRequested) {
            focusRequested = true
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }

    ChromeScreen(
        chrome = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("search-back"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_back),
                        contentDescription = stringResource(R.string.detail_back),
                        tint = colors.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.search_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp)
                        .semantics { heading() },
                )
            }
        },
        modifier = modifier
            .fillMaxSize()
            .testTag("search-screen"),
    ) { topInset ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("search-results"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = topInset + 4.dp,
                bottom = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(key = "search-field") {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = actions.onQueryChanged,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .testTag("search-field"),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.search_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_nav_search),
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    trailingIcon = if (state.query.isNotEmpty()) {
                        {
                            IconButton(
                                onClick = {
                                    actions.onQueryChanged("")
                                    keyboard?.hide()
                                },
                                modifier = Modifier.testTag("search-clear"),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = stringResource(R.string.search_clear),
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    } else {
                        null
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            actions.onSearchSubmitted(state.query)
                            keyboard?.hide()
                        },
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = letheFieldColor(),
                        unfocusedContainerColor = letheFieldColor(),
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = controlOutlineColor(),
                        cursorColor = colors.primary,
                        focusedTextColor = colors.onSurface,
                        unfocusedTextColor = colors.onSurface,
                    ),
                )
            }
            if (state.loading) {
                item(key = "search-loading") {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .testTag("search-loading"),
                        color = colors.primary,
                        trackColor = colors.surface2,
                    )
                }
            }
            when {
                state.query.isBlank() -> {
                    item(key = "recent-header") {
                        SectionHeader(
                            title = stringResource(R.string.search_recent),
                            actionLabel = if (state.recent.isNotEmpty()) {
                                stringResource(R.string.search_clear_recent)
                            } else {
                                null
                            },
                            actionTag = "search-clear-recent",
                            onAction = actions.clearRecent,
                        )
                    }
                    if (state.recent.isEmpty()) {
                        item(key = "recent-empty") {
                            EmptyState(
                                title = stringResource(R.string.search_empty_recent),
                                body = stringResource(R.string.search_empty_recent_body),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 24.dp),
                            )
                        }
                    } else {
                        item(key = "recent-list") {
                            ListPanel(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                            ) {
                                Column {
                                    state.recent.forEachIndexed { index, query ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .clickable { actions.onSearchSubmitted(query) }
                                                .testTag("recent-search-$query")
                                                .padding(horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_nav_search),
                                                contentDescription = null,
                                                tint = colors.textSecondary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = query,
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = colors.onSurface,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(start = 10.dp),
                                            )
                                        }
                                        if (index < state.recent.lastIndex) {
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
                }
                state.results.isEmpty && !state.loading -> item(key = "no-results") {
                    EmptyState(
                        title = stringResource(R.string.search_no_results),
                        body = stringResource(R.string.search_no_results_body),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                    )
                }
                !state.results.isEmpty -> searchResultItems(
                    results = state.results,
                    onOpen = actions.openResult,
                    onToggleFavourite = actions.toggleFavourite,
                )
            }
        }
    }
}
