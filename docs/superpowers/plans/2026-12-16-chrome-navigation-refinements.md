# Chrome, Now Playing and Navigation Refinements — Implementation Plan

**Spec:** [2026-12-16-chrome-navigation-refinements-design.md](../specs/2026-12-16-chrome-navigation-refinements-design.md)
**Date:** 2026-12-16
**Status:** Ready to execute

## How to use this plan

- One task = one logical commit. Do not squash tasks together; do not commit target
  code before its task's verification is understood.
- Android compilation is offloaded. Use the existing GitHub Actions `CI` workflow for
  lint, JVM tests and APK/androidTest compilation (`bash scripts/ci-android.sh`), and
  `nightly.yml` for instrumented tests. Only run Gradle locally with the user's explicit
  approval, one heavy build at a time, and pin `ANDROID_SERIAL=emulator-5554` so the LAN
  TV is untouched.
- The repo is public, so Actions minutes are not a concern; still do not start an
  emulator or run local Android builds without approval.
- No version bump, signing change, tag or release.
- No new dependencies.
- Keep every user-visible string in `app/src/main/res/values/strings.xml`.
- While Phase 3 converts screens one group at a time, `LetheScaffold` still applies
  `statusBarsPadding()`. `ChromeScreen` measures its actual chrome stack height, which
  includes consumption-aware `statusBarsPadding()`, so converted screens render without
  double top padding until Task 3.6 flips the shell and they become full-bleed.

## Global constraints

- App ID `dev.benyamin.lethe`; Room schema and server schema unchanged.
- Kotlin 4-space indent, Compose functions in PascalCase, immutable UI state; no
  `TrackEntity` outside the data layer.
- Every user-visible string lives in `app/src/main/res/values/strings.xml`; never
  hard-code English in composables.
- Glass material rules from `AGENTS.md`: quiet-field backdrop, floating
  `glass-chrome` stack with one shared lift and divider only between stacked bars,
  `glass-panel` blur tier, `glass-sub` non-blurred tier; glass off uses opaque rungs and
  bottom hairline chrome.
- No analytics, telemetry or crash-reporting SDK; never log tokens, headers or request
  bodies.
- No new dependencies; stop at implementation + docs (no version bump, signing, release,
  Room/server/sync change).
- Conventional commits, one logical change per commit.
- Mockup/design direction is `docs/mockups/decisions.md` plus its 2026-12-16 addendum;
  do not regenerate `docs/screenshots/`.

## Phase 1 — Shared chrome primitives

### Task 1.1 — Add `ChromeScreen`, split detail/selection chrome content, and add panel-row surface

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/components/ChromeScreen.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/ui/components/DetailHeader.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/components/SelectionBar.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/components/ListPanel.kt`

**Interfaces**
- `ChromeScreen`:
  ```kotlin
  @Composable
  fun ChromeScreen(
      chrome: @Composable () -> Unit,
      modifier: Modifier = Modifier,
      content: @Composable (topInset: Dp) -> Unit,
  )
  ```
  - Root fills the parent with `.screenBackground()`.
  - Uses a `SubcomposeLayout` (or equivalent measure-before-content layout) to measure
    the chrome slot first: `GlassChromeStack(Modifier.fillMaxWidth()) { Box(Modifier.statusBarsPadding()) { chrome() } }` aligned TopCenter.
  - `topInset` passed to content is the measured chrome stack height (status bar
    padding included when not consumed by an ancestor).
  - Content is subcomposed and drawn behind the chrome in a full-size layer carrying
    `hazeContentSource()`; chrome is placed over it at the top.
- `DetailHeader.kt` adds, preserving current visual options:
  ```kotlin
  @Composable
  fun DetailChromeBar(
      onBack: () -> Unit,
      modifier: Modifier = Modifier,
      topLabel: String? = null,
      actions: @Composable RowScope.() -> Unit = {},
  )

  @Composable
  fun DetailHeaderContent(
      title: String,
      modifier: Modifier = Modifier,
      subtitle: String? = null,
      meta: String? = null,
      footnote: String? = null,
      artworkHash: String? = null,
      artworkShape: Shape = RoundedCornerShape(12.dp),
      artworkArtist: String = "",
      showArtwork: Boolean = artworkHash != null,
      artwork: (@Composable () -> Unit)? = null,
  )
  ```
  - `DetailChromeBar` renders only the bar row (no `GlassChromeStack`); `topLabel` keeps
    the centred uppercase label variant, otherwise the back-arrow + actions variant.
  - `DetailHeaderContent` renders only the artwork/title/meta row block.
  - Keep the existing `DetailHeader` composable as a temporary wrapper (Column of
    `GlassChromeStack { DetailChromeBar }` + `DetailHeaderContent`) so unmigrated call
    sites keep compiling; it is deleted in Task 3.4.
- `SelectionBar.kt` adds `SelectionHeaderContent(count, onClose, onSelectAll, modifier)`
  rendering only the selection bar row; keep `SelectionHeader` as a temporary wrapper
  around `GlassChromeStack` until Task 3.3 removes it. `SelectionBar` is unchanged.
- `ListPanel.kt` adds:
  ```kotlin
  enum class PanelRowPosition { Single, First, Middle, Last }

  @Composable
  fun Modifier.panelRow(position: PanelRowPosition): Modifier
  ```
  `panelRow` paints the `glassSub` tier without per-row shadow: rounded 12 dp top
  corners for `First`/`Single`, rounded bottom corners for `Last`/`Single`, straight
  sides for `Middle`; fills with `glass.panelSub` (or `surface1` when glass off), applies
  the sub sheen, 1 dp `outlineVariant`/`glass` edge borders for the outer edges, and the
  lit top edge when glass is on for `First`/`Single`. Keep `ListPanel` unchanged.

**Steps**
1. Add `ChromeScreen` with the measured chrome slot and content inset. Confirm in a
   small local preview/Compose test that `topInset` equals the chrome height.
2. Split `DetailHeader` and `SelectionHeader` as above while keeping their old wrappers
   delegating to the new pieces.
3. Add `PanelRowPosition` and `Modifier.panelRow` using the existing glass tokens; do
   not add per-row elevation shadows.
4. No screen call sites change in this task.

**Verification**
- `bash scripts/ci-android.sh` via GitHub Actions `CI` (or an approved local run) →
  `BUILD SUCCESSFUL` (lint, JVM tests, debug APK, androidTest APK compile).
- `git diff --check` → clean.

**Commit**
`refactor(ui): add pinned chrome and panel-row primitives`

## Phase 2 — Navigation, Now Playing, Queue, Settings

### Task 2.1 — Add Now Playing to the bottom bar and show the mini player on Queue

**Files**
- `app/src/main/java/dev/benyamin/lethe/navigation/Destinations.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/components/BottomNav.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/LetheScaffold.kt`
- `app/src/main/res/drawable/ic_nav_now_playing.xml` (new)
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/dev/benyamin/lethe/navigation/DestinationsTest.kt` (new)
- `app/src/androidTest/java/dev/benyamin/lethe/NavigationTest.kt`

**Interfaces**
- `topLevelDestinations` order:
  ```kotlin
  val topLevelDestinations = listOf(
      Destination.Library,
      Destination.Queue,
      Destination.NowPlaying,
      Destination.Stats,
      Destination.Settings,
  )
  ```
- `BottomNav` label/icon branches for `Destination.NowPlaying`:
  label `R.string.nav_now_playing` ("Now Playing"); icon
  `R.drawable.ic_nav_now_playing`.
- `ic_nav_now_playing.xml`: 24 dp × 24 dp viewport, transparent fill, 1.8 dp round-cap
  stroke `#FF000000`: a circle outline (e.g. center 12,12 radius 8.5) and a centred
  play triangle outline (e.g. from ~10,8.5 to ~16.5,12 to ~10,15.5, closed) matching the
  nav icon stroke weight.
- `strings.xml`: add `nav_now_playing` = "Now Playing"; change
  `now_playing_label` from "Now playing" to "Now Playing".
- `routesWithoutMiniPlayer` becomes
  `setOf(Destination.NowPlaying.route, TAG_EDITOR_ROUTE, Destination.Onboarding.route)`
  so Queue shows the mini player above the bottom nav whenever a track exists.
- Keep `LetheApp` mini-player `onOpen` as a push:
  `navController.navigate(Destination.NowPlaying.route) { launchSingleTop = true }`;
  BottomNav tabs keep the existing tab navigation options.

**Steps**
1. Update the destinations list, the new vector icon, and BottomNav branches.
2. Remove Queue from `routesWithoutMiniPlayer`; verify the shell renders
   mini player + divider + BottomNav on Queue and BottomNav only on Now Playing.
3. Add the unit test asserting `topLevelDestinations.map { it.route }` equals
   `listOf("library", "queue", "now-playing", "stats", "settings")`.
4. Update `NavigationTest`:
   - `bottomNavOpensEachTopLevelScreen` clicks `nav-now-playing` and asserts
     `now-playing-screen` exists with no "Back" description; verifies nav tag order via
     child positions or checks all five `nav-*` tags exist.
   - `miniPlayerShowsOnDetailRoutesAndHidesOnNowPlaying`: Queue now asserts
     `mini-player` exists; Now Playing reached via `nav-now-playing` or
     `mini-player-open` asserts `mini-player` does not exist.
   - Keep `wideWindowKeepsOnePaneCappedAt640Dp`.
5. Leave `NowPlayingScreen`/`NowPlayingActions` unchanged in this task; Task 2.2
   replaces its header/actions. The route temporarily shows the old top bar alongside
   the new bottom bar, which Task 2.2 resolves.

**Verification**
- `bash scripts/ci-android.sh` via `CI` → `BUILD SUCCESSFUL`.
- `./gradlew :app:testDebugUnitTest --tests "dev.benyamin.lethe.navigation.DestinationsTest"`
  (or CI JVM test job) → pass.
- On `nightly.yml` or an approved emulator (`ANDROID_SERIAL=emulator-5554`), run
  `NavigationTest` → pass.

**Commit**
`feat(nav): add Now Playing to the bottom bar`

### Task 2.2 — Fit Now Playing without scrolling and move controls into the dock

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/nowplaying/NowPlayingScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/nowplaying/NowPlayingLayout.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/ui/nowplaying/NowPlayingViewModel.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/components/PlaybackControls.kt`
- `app/src/main/java/dev/benyamin/lethe/navigation/LetheNavHost.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/androidTest/java/dev/benyamin/lethe/ui/PlaybackUiTest.kt`
- `app/src/androidTest/java/dev/benyamin/lethe/ui/FavouritesUiTest.kt`
- `app/src/androidTest/java/dev/benyamin/lethe/ui/ArtworkUiTest.kt`
- `app/src/androidTest/java/dev/benyamin/lethe/a11y/AccessibilityTest.kt`
- `app/src/test/java/dev/benyamin/lethe/ui/nowplaying/NowPlayingLayoutTest.kt` (new)

**Interfaces**
- `NowPlayingActions` drops `openQueue`; keep `openTags`, `cycleRepeat`,
  `toggleFavourite`, transport/seek/shuffle callbacks.
- `NowPlayingScreen(state: NowPlayingUiState, actions: NowPlayingActions, modifier: Modifier = Modifier)`
  (drops `onClose`). `LetheNavHost` stops wiring `openQueue` and `onClose`.
- `NowPlayingLayout.kt`:
  ```kotlin
  internal fun artworkSizePx(
      maxWidthPx: Int,
      viewportHeightPx: Int,
      fixedHeightPx: Int,
      gapPx: Int,
      slots: Int,
      minArtworkPx: Int,
  ): Int

  @Composable
  internal fun NowPlayingFitColumn(
      viewportHeight: Dp,
      gap: Dp,
      minArtwork: Dp,
      modifier: Modifier = Modifier,
      content: @Composable () -> Unit,
  )
  ```
  - `artworkSizePx` = `min(maxWidthPx, max(minArtworkPx, viewportHeightPx - fixedHeightPx - gapPx * slots)).coerceAtLeast(0)`.
  - `NowPlayingFitColumn` expects the first child to be the artwork square; measures
    the remaining children with unbounded height, computes the artwork size with
    `artworkSizePx`, measures the artwork child with fixed square constraints, reports
    height `max(viewportHeightPx, artworkSize + fixedHeight + gap * slots)`, places the
    artwork centred horizontally at the top and the fixed children below with `gap`.
- Screen structure:
  - Wrap in `ChromeScreen(chrome = { NowPlayingHeader() }, modifier = modifier.testTag("now-playing-screen")) { topInset -> ... }`.
  - `NowPlayingHeader`: Row min height 48 dp, 16 dp horizontal padding; Text
    `now_playing_label` ("Now Playing") style `headlineMedium`, color `onSurface`,
    `semantics { heading() }`.
  - Track null: Box fillMaxSize with top padding `topInset + 16.dp`, bottom 16.dp,
    horizontal 16.dp, centered Text `now_playing_empty`.
  - Track present: `BoxWithConstraints(Modifier.fillMaxSize())`; compute
    `horizontalPadding = 16.dp`, `verticalPadding = 16.dp`,
    `viewportHeight = (maxHeight - topInset - verticalPadding * 2).coerceAtLeast(0.dp)`.
    Use `NowPlayingFitColumn(viewportHeight, gap = 16.dp, minArtwork = 96.dp, modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("now-playing-content").padding(start/end = 16, top = topInset + 16, bottom = 16))`.
    Children in order:
    1. Artwork square container: `Box(Modifier.testTag("now-playing-artwork"), contentAlignment = Alignment.Center) { Artwork(artworkHash, title, artist, modifier = Modifier.fillMaxSize()) }`.
    2. Title row: title `headlineMedium` maxLines 2 + byline `bodyMedium` maxLines 1
       weighted column; Tags 48 dp `IconButton` (`testTag("now-playing-tags")`, icon
       `ic_tag` 24 dp, contentDescription `now_playing_tags` "Tags", tint
       `textSecondary`); Heart 48 dp `IconButton` (`testTag("now-playing-favourite")`,
       unchanged favourite icon/tint/content description).
    3. Timeline/controls dock `Column(glassPanel(RoundedCornerShape(12.dp)).padding(horizontal = 16, vertical = 10), spacedBy(6))` with `SeekBar` + times row, then transport Row:
       `Spacer(Modifier.size(48.dp))`, `TransportControls(Modifier.weight(1f))`, and a
       48 dp Repeat `IconButton` (`testTag("now-playing-repeat")`) with `Icon` 24 dp
       three-state repeat drawable, `contentDescription = stringResource(R.string.now_playing_repeat)`
       ("Repeat"), tint `textSecondary` for Off else `onSurface`, semantics
       `stateDescription` from `now_playing_repeat_off`/`_all`/`_one`, onClick
       `actions.cycleRepeat`.
    4. `PlaybackModeSelector(shuffle, actions.toggleShuffle)` unchanged.
  - Delete the bottom `GlassChromeStack` secondary action bar, the down-arrow close
    button, and the old screen-level top chrome.
- `PlaybackControls.kt`: delete `SecondaryPlaybackActions` and `SecondaryAction`; keep
  `TransportControls`, `PlaybackModeSelector`, `formatTime`.
- `strings.xml`: remove `now_playing_close` and `now_playing_queue`; keep repeat/tags
  strings.

**Steps**
1. Add `NowPlayingLayout.kt` with the helper and fit layout.
2. Rewrite `NowPlayingScreen` around `ChromeScreen` and the layout above; keep
   `DisposableEffect` keep-screen-on behavior.
3. Remove `openQueue` wiring from `NowPlayingActions`/`LetheNavHost` and `onClose` from
   the route; delete `SecondaryPlaybackActions`/`SecondaryAction`.
4. Update every test call site of `NowPlayingActions` and `NowPlayingScreen`:
   remove `openQueue` and `onClose` arguments in `PlaybackUiTest`, `FavouritesUiTest`,
   `ArtworkUiTest`, `AccessibilityTest`.
5. Update `PlaybackUiTest`:
   - In `nowPlayingTogglesPlaybackAndPlaybackMode`: remove `onNodeWithText("Repeat")`
     assertions and `now-playing-queue`; assert `now-playing-repeat` has content
     description "Repeat" and cycles state descriptions off→all→one→off; assert
     `now-playing-tags` calls `openTags`; assert no `now-playing-queue` exists.
   - Replace `nowPlayingScrollsToReachEveryControlOnAShortScreen` with
     `nowPlayingScrollsAsFallbackBelowTheArtworkFloor`: render at 360×420 dp with a long
     wrapping title; assert `now-playing-content` `VerticalScrollAxisRange.maxValue() > 0f`;
     scroll to `now-playing-seek`, `now-playing-shuffle`, `now-playing-play-pause`,
     `now-playing-next` and assert each exists/in bounds.
   - Replace `nowPlayingDoesNotScrollWhenTheContentFits` with
     `nowPlayingFitsAtNormalPhoneSizeWithoutScrolling`: render at 360×640 dp with a
     long title; assert `now-playing-content` `VerticalScrollAxisRange.maxValue() == 0f`;
     assert `now-playing-artwork`, `now-playing-tags`, `now-playing-favourite`,
     `now-playing-repeat`, `now-playing-seek`, `now-playing-shuffle` exist.
   - Update `tappingAQueueItemMakesItCurrent` only for compile (queue card assertion is
     removed in Task 2.3).
6. Add `NowPlayingLayoutTest` JVM tests for `artworkSizePx`: width-limited, height-limited,
   minimum floor, and zero/negative slots/clamp cases.

**Verification**
- `bash scripts/ci-android.sh` via `CI` → `BUILD SUCCESSFUL`.
- `./gradlew :app:testDebugUnitTest --tests "dev.benyamin.lethe.ui.nowplaying.NowPlayingLayoutTest"`
  (or CI JVM test job) → pass.
- On `nightly.yml` or an approved emulator: run `PlaybackUiTest`, `ArtworkUiTest`,
  `FavouritesUiTest`, `AccessibilityTest` → pass (update queue tag assertion in the
  same branch if Task 2.3 is not landed yet, or land 2.2/2.3 together in one push).

**Commit**
`feat(now-playing): fit the page and move controls into the dock`

### Task 2.3 — Remove the Queue current-track card

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/queue/QueueScreen.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/androidTest/java/dev/benyamin/lethe/ui/PlaybackUiTest.kt`

**Interfaces**
- Remove `CurrentTrackPanel`, the `current` lookup, its import usage, and strings
  `queue_now_playing`, `queue_playing`, `queue_paused`.
- Keep Queue's title/overflow header, empty state, drag/reorder, favourite, remove,
  save-as-playlist, and clear-confirm behavior unchanged.

**Steps**
1. Delete `CurrentTrackPanel` and its call in `QueueScreen`.
2. Remove the unused strings and any now-unused imports (e.g. `accentPanel` if no
   remaining reference in the file).
3. Update `PlaybackUiTest.tappingAQueueItemMakesItCurrent`: drop the
   `queue-now-playing-title` assertion; keep the selected-state assertions (and assert
   the removed tag does not exist if useful).
4. Confirm `QueueActionsTest` still compiles/passes.

**Verification**
- `bash scripts/ci-android.sh` via `CI` → `BUILD SUCCESSFUL`.
- On `nightly.yml` or approved emulator: `PlaybackUiTest` and `QueueActionsTest` →
  pass.

**Commit**
`feat(queue): remove the custom now-playing card`

### Task 2.4 — Space Settings cards evenly

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/settings/SettingsScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/settings/SettingsRows.kt`

**Interfaces**
- `SettingsSection`:
  ```kotlin
  @Composable
  fun SettingsSection(
      title: String,
      modifier: Modifier = Modifier,
      titleTopPadding: Dp = 20.dp,
      content: @Composable ColumnScope.() -> Unit,
  )
  ```
  heading text uses `padding(start = 4.dp, top = titleTopPadding, bottom = 8.dp)`.
- `SettingsScreen` LazyColumn gets `verticalArrangement = Arrangement.spacedBy(16.dp)`;
  every `SettingsSection(...)` call in `SettingsScreen` and `PermissionsSection` passes
  `titleTopPadding = 4.dp`.
- About/Sync setup callers keep the default 20 dp.

**Steps**
1. Add the parameter default and use it in `SettingsSection`.
2. Add the `spacedBy(16.dp)` arrangement and pass `titleTopPadding = 4.dp` in the
   main Settings screen only.
3. Keep existing contentPadding/top chrome behavior until Task 3.2 converts Settings to
   `ChromeScreen`.

**Verification**
- `bash scripts/ci-android.sh` via `CI` → `BUILD SUCCESSFUL`.
- On `nightly.yml` or approved emulator: `SettingsUiTest` → pass; manual visual check
  of the appearance cards' 16 dp gaps (also covered in the final gate).

**Commit**
`fix(settings): space the settings cards evenly`

## Phase 3 — Full-bleed pinned chrome migration

### Task 3.1 — Convert Library and its tabs to pinned chrome

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/library/LibraryScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/HomeTab.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/SongsTab.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/FavouritesTab.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/AlbumsTab.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/ArtistsTab.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/GenresTab.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/PlaylistsTab.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/FoldersTab.kt`

**Interfaces / structure**
- `LibraryScreen` (not selecting): wrap tabs in
  `ChromeScreen(chrome = { header row + HorizontalDivider + LibraryTabBar }) { topInset -> ... }`,
  provide `LocalLibraryChromeInset provides topInset` to the tab content, and remove
  the outer `Box`/`GlassChromeStack`/`hazeContentSource()` overlays. Header/test tags
  (`library-screen`, `library-header`, `library-search`, `library-tab-*`) stay.
- Selection mode: when `selection.active`, LibraryScreen renders the active tab in the
  existing weighted content box and keeps `SelectionBar` below it. `SongsTab`,
  `FavouritesTab`, `FoldersTab` wrap their content in a `ChromeScreen(chrome = { SelectionHeaderContent(...) })`
  when selecting, using the returned `topInset` for content padding; `FoldersTab` empty
  state stays unchanged.
- Tabs whose content already fills behind chrome (`HomeTab`, `AlbumsTab`, `ArtistsTab`,
  `GenresTab`, `FoldersTab`) apply `LocalLibraryChromeInset` inside their scroll
  container (`contentPadding`/inner padding) so rows scroll under chrome; remove any
  outer `padding(top = LocalLibraryChromeInset)` that would clip content below chrome.
- `SongsTab`, `FavouritesTab`, `PlaylistsTab`: convert to one `LazyColumn` per tab with
  the leading row as the first scroll item (Songs count/sort/filter row; Favourites
  `PlayShuffleRow`; Playlists `SectionHeader` + New action) and list rows styled with
  `Modifier.panelRow(...)` (`Single/First/Middle/Last` by index; keep internal
  dividers) instead of wrapping a separate `ListPanel`/`LazyColumn`; apply top inset as
  its `contentPadding` top so the whole tab scrolls under chrome. Keep existing test
  tags (`library-songs`, `library-favourites`, `library-playlists`, `songs-count`,
  `songs-sort`, `songs-filter`, `playlists-new`, `playlist-row-*`, `favourite-*`, etc.).
- Favourites play/shuffle hides in selection mode as before; Songs sort/filter stays
  visible while selecting or as currently rendered (do not change visibility rules).

**Steps**
1. Convert LibraryScreen wrapper and normal chrome; keep tab bar and selection bar
   wiring.
2. Move `LocalLibraryChromeInset` inside scroll containers for Home, Albums, Artists,
   Genres, Folders.
3. Convert Songs, Favourites, Playlists to the single-LazyColumn + panel-row layout
   and add selection-mode ChromeScreen wrapper for Songs/Favourites/Folders.
4. Remove per-screen `hazeContentSource()` and old `GlassChromeStack` usage from these
   files.

**Verification**
- `bash scripts/ci-android.sh` via `CI` → `BUILD SUCCESSFUL`.
- On `nightly.yml` or approved emulator: `LibraryTabsTest`, `FavouritesUiTest`,
  `NavigationTest`, `AccessibilityTest` → pass.
- Manual: Songs/Favourites/Playlists leading rows scroll under chrome; selection mode
  shows pinned selection chrome on Songs/Favourites/Folders.

**Commit**
`feat(library): pin the top chrome and scroll tabs beneath it`

### Task 3.2 — Convert Queue, Stats and Settings to pinned chrome

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/queue/QueueScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/stats/StatsScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/settings/SettingsScreen.kt`

**Interfaces / structure**
- `QueueScreen`: wrap in `ChromeScreen(chrome = { Queue title row + overflow })`; content
  column applies `topInset + 16.dp` top and 16 dp bottom inside the existing
  scrollable content; remove `chromeHeight`/old overlay Box.
- `StatsScreen`: wrap in `ChromeScreen(chrome = { Stats title + year chip row })`;
  `StatsContent` takes the inset (e.g. `topInset: Dp` parameter) and sets its
  `contentPadding` top to `topInset + 8.dp`; empty/loading branches apply topInset; keep
  test tags and menus.
- `SettingsScreen`: wrap in `ChromeScreen(chrome = { Settings title + version chip })`;
  LazyColumn contentPadding top becomes `topInset + 8.dp` (replacing 56 dp); keep the
  16 dp spacing and `titleTopPadding = 4.dp`; remove old Box/GlassChromeStack overlay.
- Remove screen-level `.hazeContentSource()` where ChromeScreen supplies it.

**Verification**
- `bash scripts/ci-android.sh` via `CI` → `BUILD SUCCESSFUL`.
- On `nightly.yml` or approved emulator: `QueueActionsTest`, `StatsTest`,
  `SettingsUiTest`, `AccessibilityTest` → pass.

**Commit**
`feat(ui): pin chrome on Queue, Stats and Settings`

### Task 3.3 — Convert detail pages to whole-page lazy panel scroll

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/detail/AlbumScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/detail/ArtistScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/detail/GenreScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/detail/FolderScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/detail/DetailTrackList.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/playlist/PlaylistScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/components/SelectionBar.kt` (delete old
  `SelectionHeader` wrapper once migrated)

**Interfaces / structure**
- Each detail page becomes
  `ChromeScreen(chrome = { if (selection.active) SelectionHeaderContent(...) else DetailChromeBar(...) }) { topInset -> Box(Modifier.fillMaxSize()) { LazyColumn(...); if (selection.active) SelectionBar(Modifier.align(Alignment.BottomCenter), ...) } }`.
- Single `LazyColumn` per page, `testTag` preserved (`album-tracks`, `artist-tracks`,
  `genre-tracks`, `folder-tracks`, `playlist-tracks`); `contentPadding` top
  `topInset + 8.dp`, horizontal 16 dp, bottom 16 dp (or 80 dp while selecting to clear
  the 64 dp SelectionBar).
- Non-selecting header items: `DetailHeaderContent(...)` first, then `PlayShuffleRow`
  when tracks exist and any existing page-specific actions (e.g. Remove from device
  button); section headers and album cards (Artist) remain.
- Track/folder/playlist rows rendered as individual `LazyColumn` items with
  `Modifier.panelRow(position)` around the row content (`index`/`count` mapped to
  `Single`, `First`, `Middle`, `Last`), keeping existing internal dividers. Playlist
  reorder rows (`PlaylistTrackEditRow`) keep drag offsets/test tags and use the same
  panel-row surface.
- While selecting: hide header content/PlayShuffle as before; show pinned
  `SelectionHeaderContent(count, onClose, onSelectAll)`; keep `SelectionBar` actions.
- `PlaylistScreen`: preserve `topLabel` bar, reorder Done button / overflow menu in the
  pinned bar, `PlaylistTracksHeader` item, edit/rename/delete sheets, and reorder drag
  behavior.
- Remove the temporary `SelectionHeader` wrapper.

**Verification**
- `bash scripts/ci-android.sh` via `CI` → `BUILD SUCCESSFUL`.
- On `nightly.yml` or approved emulator: `DetailPagesTest`, `PlaylistFlowTest`,
  `PlaylistTest`, `PlaylistMembershipTest`, `BulkEditTest`, `MergeTest`,
  `FavouritesUiTest`, `QueueActionsTest`, `AccessibilityTest` → pass.
- Manual: detail title/artwork scroll under pinned bar; selection mode header pinned and
  action bar reachable.

**Commit**
`feat(detail): scroll detail pages beneath the pinned chrome`

### Task 3.4 — Convert remaining DetailHeader screens to pinned chrome

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/settings/AboutScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/settings/DataScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/settings/LibraryDataScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/settings/StatsDataScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/sync/StorageScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/sync/ExclusionsScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/sync/NetworkSettingsScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/conflicts/ConflictInboxScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/conflicts/ConflictDetailScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/components/DetailHeader.kt` (delete old
  `DetailHeader` wrapper after all call sites are converted)

**Interfaces / structure**
- Each screen wraps its body in
  `ChromeScreen(chrome = { DetailChromeBar(onBack, topLabel = ...) }) { topInset -> ... }`.
- Move `DetailHeaderContent(...)` inside the existing scroll container (LazyColumn
  first item or verticalScroll first content with top padding) and make the scroll
  content start behind chrome using top padding `topInset + 8.dp`; preserve existing
  test tags and dialogs/sheets (`AboutUiTest`, `ConflictInboxTest`, etc.).
- Exclusions `LazyColumn` and ConflictInbox `LazyColumn` use `panelRow` only if
  converting from ListPanel; otherwise keep ListPanel item inside the LazyColumn and add
  topInset padding. Preserve all existing tags.
- Delete `DetailHeader` wrapper once no references remain.

**Verification**
- `bash scripts/ci-android.sh` via `CI` → `BUILD SUCCESSFUL`.
- On `nightly.yml` or approved emulator: `AboutUiTest`, `ConflictInboxTest`,
  `SettingsUiTest`, `SyncSetupTest`, `ExclusionsTest`, `AccessibilityTest` → pass.

**Commit**
`feat(ui): pin detail chrome on secondary screens`

### Task 3.5 — Convert Search, Tag Editor, Year Review and Sync Setup

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/search/SearchScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/search/SearchResultGroups.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/tags/TagEditorScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/recap/YearReviewScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/recap/RecapPage.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/sync/SyncSetupScreen.kt`

**Interfaces / structure**
- `SearchScreen`: `ChromeScreen(chrome = { back + "Search" title })`; content is a
  single `LazyColumn` with top padding `topInset + 4.dp`, horizontal 16 dp, bottom
  16 dp. Flatten `SearchResultGroups` into a `LazyListScope.searchResultItems(...)`
  helper (or equivalent) so result sections scroll under chrome; keep `search-screen`,
  `search-list/results` behavior, `search-field`, `search-back`, `search-clear`,
  autofocus-once, recent searches and empty/no-results states working. Preserve
  `SearchUiTest` tags.
- `TagEditorScreen`: `ChromeScreen(chrome = { EditorHeader(...) })`; content column has
  the existing scrolling `EditorFields` (top padding `topInset + 8.dp`) and the bottom
  `GlassChromeStack` actions row; loading/missing states apply topInset; preserve
  `tag-screen`, `tag-loading`, `tag-back`, field tags.
- `YearReviewScreen`: `ChromeScreen(chrome = { header row (`recap-close`, year, `recap-share`) + HorizontalDivider(color = colors.primaryLine) })`;
  pager pages receive `topInset` padding so their scroll content starts below chrome
  (pass topInset into `RecapPageContent` or apply outer padding around pager); keep
  story dots, pager tests, share flow.
- `SyncSetupScreen`: `ChromeScreen(chrome = { back + title + SyncHeaderChip })`; move
  the `LazyColumn` into `ChromeScreen` content and replace its 56 dp top contentPadding
  with `topInset + 8.dp`; keep all dialog/network-permission behavior and test tags.

**Verification**
- `bash scripts/ci-android.sh` via `CI` → `BUILD SUCCESSFUL`.
- On `nightly.yml` or approved emulator: `SearchUiTest`, `TagEditorTest`, `RecapTest`,
  `SyncSetupTest`, `AccessibilityTest` → pass.

**Commit**
`feat(ui): float chrome on search, editors and sync setup`

### Task 3.6 — Make the top chrome span the status bar

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/LetheScaffold.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/onboarding/OnboardingScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/nowplaying/NowPlayingScreen.kt` (if any
  fallback inset/chrome remnants remain)
- Any converted screens still carrying duplicate `.hazeContentSource()` or hardcoded
  top chrome heights/insets.

**Steps**
1. Remove `.statusBarsPadding()` from `LetheScaffold`'s content box (and unused import);
   keep navigation-bar padding behavior unchanged.
2. Add `.statusBarsPadding()` to `OnboardingScreen`'s root/scroll setup so the unchanged
   onboarding flow keeps its current top inset.
3. Grep the migrated screens for leftover `GlassChromeStack` overlay usage at the top
   (except `SelectionBar` bottom action bar and shell bottom bars) and leftover
   `.hazeContentSource()`; remove only duplicates now owned by `ChromeScreen`.
4. Verify glass-off mode: `ChromeScreen` uses the existing `GlassChromeStack` opaque
   surface2 + bottom hairline with the same full-bleed geometry.

**Verification**
- `bash scripts/ci-android.sh` via `CI` → `BUILD SUCCESSFUL`.
- On `nightly.yml` or approved emulator: full affected suite (`NavigationTest`,
  `PlaybackUiTest`, `DetailPagesTest`, `LibraryTabsTest`, `SettingsUiTest`,
  `SearchUiTest`, `TagEditorTest`, `RecapTest`, `SyncSetupTest`, `AboutUiTest`,
  `ConflictInboxTest`, `AccessibilityTest`, plus existing suites) → pass.
- Manual: top bar background spans behind the status bar on every shell screen in
  Light/Dark/OLED with glass on and off; content visibly scrolls under and blurs.

**Commit**
`feat(ui): make the top chrome span the status bar`

## Phase 4 — Documentation

### Task 4.1 — Document the chrome, Now Playing, Queue and Settings changes

**Files**
- `AGENTS.md`
- `docs/architecture.md`
- `README.md`
- `docs/accessibility.md`
- `docs/mockups/decisions.md`

**Content**
- `AGENTS.md` Design: update the Glass bullet to describe full-bleed pinned top chrome
  on every shell screen, content scrolling/blurring under it, detail pages scrolling as
  one page with lazy panel rows, Now Playing as a bottom-bar page with standard header,
  16 dp fit layout + 96 dp artwork floor/scroll fallback, Repeat in the dock, Tags
  before heart, Queue mini player, 5-tab order and Settings 16 dp card spacing.
- `docs/architecture.md` App/playback bullets: update bottom destinations, mini player
  visibility (Queue included; hidden on Now Playing/Tag editor/Onboarding/selection),
  Now Playing tab/layout, pinned chrome shell, and Settings spacing.
- `README.md` Features: update the queue/navigation bullet to mention the Now Playing
  bottom-bar page, full-screen reorderable Queue tab, and mini player on Queue/detail
  screens as appropriate.
- `docs/accessibility.md`: update Now Playing TalkBack order (header/title, tags,
  favourite, seek, transport with Repeat, playback mode), Queue order (header/overflow,
  queue rows, clear; no now-playing card), dynamic-type note (Now Playing fits at normal
  scale; artwork shrinks to 96 dp floor; scroll fallback below that/huge font scales;
  title/byline maxLines), and mark the manual TalkBack pass as pending re-verification
  for the changed screens rather than claiming it was rerun. Keep the document's
  headings/automated-check sections accurate.
- `docs/mockups/decisions.md`: append a dated `**Addendum (2026-12-16):**` noting the
  new full-bleed floating top chrome, Now Playing as center bottom-bar page with
  standard header / fit layout / dock Repeat / tags by heart, Queue mini player, and
  Settings 16 dp spacing supersede the corresponding parts of the 2026-12-16 shots;
  leave historical notes/release docs and `docs/screenshots/` untouched.

**Verification**
- `grep -R "Close now playing\|now_playing_queue\|queue_now_playing\|Now Playing/Queue\|Repeat/Queue/Tags" docs/accessibility.md docs/architecture.md README.md AGENTS.md`
  returns only intentional historical references (none stale for the new UI).
- `git diff --check` → clean.
- Read the changed sections and confirm no claim of a completed new manual TalkBack
  pass or regenerated screenshots remains.

**Commit**
`docs: document the chrome, Now Playing and navigation refinements`

## Final verification gate

Run after Task 4.1. No commit; this is the handoff evidence.

**Build / static**
- GitHub Actions `CI` (`bash scripts/ci-android.sh`): `:app:lintDebug`,
  `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest` green.
- `git diff --check` → clean.

**Instrumented**
- GitHub Actions `nightly.yml` or an approved local emulator with
  `ANDROID_SERIAL=emulator-5554`: affected classes green:
  `NavigationTest`, `PlaybackUiTest`, `QueueActionsTest`, `LibraryTabsTest`,
  `DetailPagesTest`, `PlaylistFlowTest`, `PlaylistTest`, `SettingsUiTest`,
  `SearchUiTest`, `TagEditorTest`, `RecapTest`, `SyncSetupTest`, `AboutUiTest`,
  `ConflictInboxTest`, `FavouritesUiTest`, `ArtworkUiTest`, `AccessibilityTest`.
- Confirm `NowPlayingLayoutTest` (JVM) covers artwork sizing and passes.

**Manual visual/behavior pass (phone)**
- Top bar in Light, Dark and OLED with glass on: spans behind status bar, shows
  content blurred underneath while scrolling, one shared lift, divider only between
  stacked bars; glass off: same layout with opaque surface2 chrome and bottom hairline.
- Detail/secondary pages: title/artwork scrolls under pinned bar; selection header
  pinned while selecting; SelectionBar reachable; Playlist reorder Done/menu work;
  Search results scroll under chrome; Tag editor bottom actions visible; Year Review
  primaryLine divider pinned; Sync setup chip/header pinned.
- Bottom bar: Library · Queue · Now Playing · Stats · Settings; tapping each switches
  without stacking; mini player on Queue docked above nav; hidden on Now Playing, Tag
  editor, Onboarding, selection mode or no track; tapping mini player from a detail
  page opens Now Playing and back returns to the detail page.
- Now Playing: standard "Now Playing" header; fits without scrolling on a normal phone
  (no scroll range at 360×640); Repeat cycles off/all/one in the dock with play
  centred; Tags icon before the heart opens the tag editor; no bottom action bar/Queue
  action/close arrow; empty state shows header, "Nothing is playing", bottom nav only;
  short viewport/large font falls back to scrolling below the 96 dp artwork floor.
- Settings: uniform 16 dp gaps between appearance and section cards; section headings
  not doubled.
- Manual TalkBack order spot-check for Now Playing/Queue and note the doc's
  re-verification requirement.

## Dependencies / ordering

- Task 1.1's `ChromeScreen`, `DetailChromeBar`/`DetailHeaderContent`,
  `SelectionHeaderContent` and `panelRow` must land before Task 2.2 (Now Playing) and
  all Phase 3 conversions.
- Task 2.1 must land before 2.2/2.3 route/visibility behavior is final; 2.2 and 2.3 can
  land in either order once 2.1 is in, but land 2.3 before running the Playback queue
  test expectation final.
- Task 2.4 is independent of 3.x; Task 3.2 updates Settings top padding after 2.4.
- Phase 3 order: top-level tabs (3.1), other top-level (3.2), detail pages (3.3),
  secondary screens (3.4), Search/Tag/Recap/Sync (3.5), shell flip (3.6). `LetheScaffold`
  keeps `statusBarsPadding()` until 3.6; all screens must be converted before 3.6.
- Task 4.1 follows all code and test changes; final gate runs last.
- No server/Room/sync work is needed; no server deployment ordering applies.

## Risks + rollback

- **Chrome measurement/Haze ordering.** If `ChromeScreen`'s SubcomposeLayout or
  haze-source z-order misbehaves, keep the measured-height approach but verify
  `GlassChromeStack`/`hazeContentSource` layering; fall back to measuring via
  `onSizeChanged` with a small first-frame settle rather than reverting the design.
- **Incremental migration double padding or missing padding.** Prove Compose inset
  consumption when converting the first screen (Task 3.1) by checking chrome height
  before Task 3.6: `statusBarsPadding` inside `ChromeScreen` must add 0 while the
  scaffold still pads. If it does not, move Task 3.6's shell flip earlier and add
  temporary status bar padding to unconverted screens instead of shipping double
  padding.
- **Library tab visual change.** Songs/Favourites/Playlists move from full-height
  `ListPanel` cards to content-height panel rows; verify the card look and test tags in
  all three tabs (columns/headers/empty states) manually and in `LibraryTabsTest`.
- **Detail page scroll/selection bottom clearance.** `SelectionBar` overlays the
  scroller; ensure content bottom padding (≥80 dp) prevents the last row from hiding
  under it and that drag reorder still maps indices correctly.
- **Now Playing floor fallback.** Keep `verticalScroll` as fallback and ensure the fit
  layout reports `max(viewport, natural)`; test 360×640 no-scroll and 360×420 scroll.
- **Mini player/back-stack behavior.** Bottom-bar uses tab navigation; mini player push
  keeps detail back stack. Verify with NavigationTest and manual detail-page flow.
- **Rollback.** Revert the feature commits; no data/schema/server/sync state changes
  need cleanup.

## Open questions

None. Every decision in the spec is `decided` or explicitly `assumed` (D3, D16, D28,
D29).
