# Playback, Favourites and Navigation Refinements — Design Spec

**Status:** Final
**Date:** 2026-12-10
**Mockup direction:** [docs/mockups/decisions.md](../../mockups/decisions.md) — Quiet Current, approved 2026-12-05. Reference states: `01-home-*`, `04-now-playing-*`, `05-queue-*`. No new mockup pass; the approved direction is reused.

## Objective / why

v0.1.3 is functionally complete but still carries rough edges from the first
release: Now Playing wastes vertical space and draws a ring around the seek
thumb, repeat has no visual state, there is no way to mark a song as a
favourite, search sits in the bottom bar, the mini player disappears on detail
pages, and a dismissed playback notification never comes back until playback
restarts. This batch closes those gaps in one coherent pass. It also promotes
Queue to a real destination, makes folder selection operate on whole subtrees,
and gives the launcher icon the smaller foreground the user asked for. Favourites
are first-class library data: they survive sync, conflict resolution and the
explicit app-data backup, because "own your library" means the flag is not a
device-local preference.

## Success criteria / definition of done

1. Now Playing uses the available height instead of leaving a dead block:
   section gaps grow only up to 32 dp, the remaining height is centred, and the
   screen scrolls instead of clipping on short viewports or large font scales.
2. The seek thumb has no ring or one-pixel orbit in Light, Dark or OLED. The
   4 dp track is cleanly interrupted by a 20 dp background gap centred on the
   thumb, and the thumb centre follows the thumb geometry at both ends.
3. Repeat has three visibly distinct 24 dp icon states (off / all / one). The
   visible label always reads "Repeat", the icon does not resize, the tint is
   `textSecondary` when off and `onSurface` otherwise, and TalkBack receives the
   current state as a state description.
4. A filled/outline heart appears on Now Playing and beside every song row in
   every list and in the queue. It is hidden in selection mode and uses the
   primary accent when filled.
5. A **Favourites** tab sits directly after Songs, with a title-sorted list,
   Play and Shuffle, availability labels and the same row overflow menu as
   Songs. Its empty state is "No favourites yet" / "Tap the heart on any song
   to add it here."
6. Home shows a Favourites panel only once at least one track is favourited,
   positioned after Continue and before Playlists, with a count, Play all and
   See all. See all selects the Favourites tab.
7. Favourites survive a sync round trip between two devices, a conflict review,
   and an app-data ZIP export/restore with no server configured.
8. The disabled Share action is gone from Now Playing; the Year in Review share
   button still works. The three remaining secondary actions are evenly spaced.
9. Search is opened from a header icon in Library, not from the bottom bar. The
   search screen has a back arrow, autofocuses on first open, and does not force
   the keyboard open when returning from a result.
10. The mini-player card is visible on every route except Now Playing, Queue,
    Tag editor and Onboarding; on non-top-level routes it sits above the
    navigation-bar inset without a bottom nav. Its buttons are play/pause and
    close, and close stops playback, clears the queue, hides the card and
    dismisses the notification without a confirmation.
11. Queue is a top-level destination. Bottom destinations read Library, Queue,
    Stats, Settings. Queue uses a standard top-level heading, has no back
    arrow, keeps its overflow menu, and hides the mini player.
12. Tapping a folder row while a selection is active toggles every track in
    that folder and its subfolders. Long-press starts the selection. This works
    on the Folders tab and on subfolder rows inside a folder page. Folder chips
    show recursive counts and the Folders tab shows the selection header and
    action bar.
13. The adaptive launcher foreground and monochrome layers are 20% smaller on
    both axes; the splash glyph is unchanged; the Home header uses the blue
    `LetheMark` at 32 dp instead of the "L" tile.
14. After a notification is swiped away, reopening the app re-posts it with the
    queue, track and position preserved and the player paused, not playing.
    The mini-player play button starts playback from that idle state.
15. Room is version 5 and the server schema is version 2. Upgrading the server
    first is documented; an existing v0.1.3 app still opens a v5 database only
    through the shipped migration, and rollback constraints are stated.
16. `:app:testDebugUnitTest`, `:app:lintDebug`, the selected instrumented
    suites, `cargo fmt --check`, `cargo clippy -D warnings`, `cargo test` and
    `actionlint` pass. No user-visible English is hard-coded in composables.

## Scope

### In scope

- Now Playing layout, seek thumb/track, repeat icons and label, Share removal.
- Favourites: Room column and migration, DAO queries, repository, sync payload,
  server schema, conflict field, app-data backup, Now Playing heart, row hearts,
  Favourites tab, Home panel.
- Queue: bottom destination, top-level header, mini-player hiding, heart row.
- Search: Library header entry, standalone route, back arrow, one-time focus.
- Mini-player: visibility rules, close button, queue shortcut removal.
- Playback notification restoration after dismissal, and play-from-idle.
- Folder selection subtrees, recursive counts, Folders-tab selection chrome.
- Launcher foreground/monochrome scale, Home `LetheMark`.
- Docs: architecture, server upgrade/rollback, README feature list.
- String resources and accessibility state descriptions.

### Non-goals (explicitly out)

- Tag editing on album, artist, genre or folder pages. It already works through
  long-press selection; this batch adds no new tag-editing surface.
- A permanent release key, version bump, signing changes or publishing. v0.1.3's
  test key stays until the separate release task.
- Refreshing `docs/screenshots/`. The 2026-12-08 set stays as the approved
  design reference; the next release capture replaces the affected shots.
- New mockups or a departure from Quiet Current.
- New dependencies, analytics, telemetry or crash reporting.
- A server API version bump. The HTTP API stays `v1`; only the SQLite schema
  moves to 2.
- Reworking the queue drag/reorder, stats, sync scheduling or Android 17 local
  network permission flows.
- A separate Favourites route, playlist-style management, or a favourites sort
  and filter surface.

## Decision log

| # | Decision | Rationale | Status | Source |
| --- | --- | --- | --- | --- |
| D1 | Ship this batch as one phased plan: polish, navigation, favourites, library editing, icon/notification. | The changes share navigation and data seams; separate plans would collide. | decided | user |
| D2 | Use the approved Quiet Current mockups; do not run `/mockup`. | `docs/mockups/decisions.md` already covers the visual direction. | decided | user |
| D3 | Now Playing section gaps scale between 12 dp and 32 dp; leftover height is centred; content scrolls when taller than the viewport. | Removes the top-packed dead block without clipping. | decided | user |
| D4 | Remove the 2 dp background border from the seek thumb and cut a 20 dp background gap into the track around the thumb. | The border is the half-visible orbit; the thumb is 14 dp and needs breathing room. | decided | user |
| D5 | Repeat uses three dedicated SVG icons (off, all, one) at the same 24 dp size; the label always reads "Repeat". | The user wants state in the icon, not extra text or resizing. | decided | user |
| D6 | Repeat tint is `textSecondary` when off and `onSurface` for all/one. | Off should read as inactive without disappearing. | decided | user |
| D7 | Repeat exposes its state to accessibility as a state description while the visible label stays "Repeat". | Icon-only state must still be announced. | decided | user |
| D8 | Favourites sync between devices through the server: Room v5, server schema v2. | Favourites are library data, not a device preference. | decided | user |
| D9 | The Favourites tab sits directly after Songs. | Keeps track-oriented views together. | decided | user |
| D10 | Queue becomes a top-level destination and hides the mini player. | Queue is a full playback surface, not a child of Now Playing. | decided | user |
| D11 | The mini-player card shows on every route except Now Playing, Queue, Tag editor and Onboarding, pinned above the navigation-bar inset. | Playback should stay reachable from detail pages. | decided | user |
| D12 | Search moves to a Library header icon on a route with no top-level destination, gets a back arrow, and focuses only on first open. | Frees the bottom bar; returning from a result should not cover it with the IME. | decided | user |
| D13 | Bottom destinations, left to right: Library, Queue, Stats, Settings. | Four balanced destinations; Search is no longer one. | decided | user |
| D14 | Queue uses a `headlineMedium` heading with 16/8 padding; the back arrow and `QueueActions.close` are removed; the overflow menu stays. | Matches Stats and other top-level pages. | decided | user |
| D15 | Mini-player buttons are play/pause and close; the queue shortcut is removed. | Queue is one tap away in the bottom bar. | decided | user |
| D16 | Close stops playback, clears the queue, hides the card and notification, with no confirmation. | Explicit stop should be immediate; the queue is reconstructable. | decided | user |
| D17 | After a notification dismissal, every app foreground re-posts it with the queue and position preserved, paused. | The user should never lose controls after a swipe. | decided | user |
| D18 | Favourites list is title-sorted with Play/Shuffle, all non-deleted favourites, availability labels and the standard row menu. | Simple, predictable, and consistent with Songs. | decided | user |
| D19 | The heart sits after the duration and before the overflow menu, hidden in selection mode, accent-filled when on. | One predictable position across every list. | decided | user |
| D20 | Favourites travel as a normal track field; last writer wins and the conflict inbox can show it. | Reuses the existing entity/conflict machinery. | decided | user |
| D21 | Favourites rows behave exactly like Songs rows, including merge/delete/remove/download. | No special-case list behaviour. | decided | user |
| D22 | Home shows the Favourites panel only when at least one favourite exists, after Continue and before Playlists. | Avoids an empty permanent section. | decided | user |
| D23 | While selection is active, tapping a folder row toggles its whole subtree; long-press starts selection. | Folder-level bulk actions should not require opening every folder. | decided | user |
| D24 | Folder counts become recursive. | The chip should match what tapping the folder selects. | decided | user |
| D25 | The Folders tab shows the selection header and action bar. | Selection must be operable without leaving the tab. | decided | user |
| D26 | Shrink the launcher foreground and monochrome layers 20% on both axes; leave the splash glyph unchanged. | The user wants a smaller home-screen mark while keeping the splash. | decided | user |
| D27 | Replace the Home header "L" tile with the existing blue `LetheMark` at 32 dp. | One brand mark everywhere. | decided | user |
| D28 | Remove Share from Now Playing only; keep the Year in Review share; space the three remaining actions evenly. | The action was always disabled and untruthful. | decided | user |
| D29 | Do not add tag-editing UI to detail pages; long-press selection already provides it. | The existing flow was confirmed as sufficient. | decided | user |
| D30 | The queue row heart sits between the duration and the remove button. | Same reading order as other rows. | decided | user |
| D31 | Queue's bottom-nav icon is a new 24 dp outline icon matching the existing nav set. | The detail `ic_queue` glyph does not match the nav style. | decided | user |
| D32 | The mini-player close uses `ic_close`. | Consistent with other dismiss actions. | decided | user |
| D33 | Upgrade the server image before the app; no version gating or graceful fallback. | An old server drops the favourite field and could clear it on the next pull. | decided | user |
| D34 | Include favourites in the app-data ZIP, bump `APP_DATA_VERSION` to 2, default false for older archives. | Favourites must survive export/restore without a server. | decided | user |
| D35 | Defer reference screenshot replacement to the next release capture. | Avoids an emulator capture pass in this batch; the design set remains approved. | decided | user |
| D36 | Stop at implementation: code, tests, docs and schema; no version bump, signing or publishing. | Release work is a separate task. | decided | user |
| D37 | Add no new dependencies. | Everything fits existing Room, Media3, Compose and Axum/SQLx. | decided | user |
| D38 | Empty Favourites copy: title "No favourites yet", body "Tap the heart on any song to add it here." | Friendly and action-oriented. | decided | user |
| D39 | The Now Playing heart sits beside the title block, trailing the title and byline. | Keeps the action with the song identity, not the screen chrome. | decided | user |
| D40 | Now Playing's Queue action navigates to the top-level Queue destination; there is no nested Queue route. | Queue is no longer a child screen. | decided | user |
| D41 | Missing and excluded tracks can be favourited; the flag is metadata and does not require a local file. | The library owns metadata independently of device availability. | decided | user |
| D42 | Favouriting marks the track dirty and advances `updatedAt`. | The existing sync pusher must see the change. | decided | user |
| D43 | Home uses the existing song-count plural and Play all queues the title order. | No new count formatting; predictable playback. | decided | user |
| D44 | All user-visible copy lives in `strings.xml`. | Repository convention. | decided | user |
| D45 | Room migration 4→5 is additive with `DEFAULT 0`. | Existing rows must remain valid and non-favourited. | decided | user |
| D46 | Server `SCHEMA_VERSION` becomes 2; API version stays `v1`; `favourite` is `#[serde(default)]`. | Old app payloads must still apply to a new server. | decided | user |
| D47 | Notification reprepare only when the controller is connected, the player is idle, items exist and there is no player error. | Avoids re-posting after a real stop or an error. | decided | user |
| D48 | Play/pause prepares the player first when it is idle. | After a dismissal, `play()` alone would resume from an idle state without a prepared source. | decided | user |
| D49 | Docs updated: `docs/architecture.md`, `docs/server.md`, `README.md`; no license inventory change. | Reflect the new schema, feature and upgrade rule. | decided | user |
| D50 | No telemetry or logging changes; tokens, headers and bodies stay unlogged. | Privacy rules are unchanged. | decided | user |
| D51 | The Favourites tab ignores the Songs sort/filter preferences. | It has one documented order: title. | decided | user |
| D52 | See all switches the Library tab to Favourites; it does not push a new route. | Keeps one Favourites surface. | decided | user |
| D53 | Library tab selection continues to persist by enum value, not ordinal. | Inserting Favourites after Songs must not restore the wrong tab. | decided | user |
| D54 | Folder "select all" selects every track under the visible root folders, one subtree query per folder. | The Folders tab has no flat track list to snapshot. | decided | user |
| D55 | Selection ends when the last selected track is removed. | Existing selection semantics already do this. | decided | user |
| D56 | Favourites panel appears only on Home, not on other tabs. | It is a Home shortcut, not repeated chrome. | decided | user |
| D57 | Conflict inbox labels the field "Favourite" and displays Yes/No. | A boolean needs readable values; localised at render time. | assumed | recommendation |
| D58 | Now Playing section gaps have a 12 dp floor, so a tight viewport scrolls rather than letting sections touch. | Preserves vertical rhythm while still removing the dead block. | assumed | recommendation |

## Architecture

### 1. Navigation and app shell

`Destination` gains no new routes. `topLevelDestinations` becomes:

```kotlin
val topLevelDestinations = listOf(
    Destination.Library,
    Destination.Queue,
    Destination.Stats,
    Destination.Settings,
)
```

`LibraryTab` becomes `Home, Songs, Favourites, Albums, Artists, Genres,
Playlists, Folders`. `LibraryTabBar` already iterates `entries`, so the new tab
appears after Songs; only its label mapping is added. The saved tab is keyed by
enum value in `SavedStateHandle`, so the insertion does not shift restored tabs.

`BottomNav` adds explicit `Destination.Queue` label and icon branches instead of
falling through to Settings. The new `ic_nav_queue.xml` uses the same 24 dp,
1.8 dp rounded-stroke outline style as `ic_nav_library`, `ic_nav_search`,
`ic_nav_stats` and `ic_nav_settings`.

`LetheScaffold` replaces its single `showBottomBar` flag with two:

```kotlin
val showNav = !selectionActive && currentRoute in topLevelRoutes
val showCard = !selectionActive &&
    playbackVisible &&
    currentRoute !in setOf(
        Destination.NowPlaying.route,
        Destination.Queue.route,
        TAG_EDITOR_ROUTE,
        Destination.Onboarding.route,
    )
```

`bottomBar` renders the mini player when `showCard`, wrapped in
`navigationBarsPadding()` only when `showNav` is false (BottomNav already pads
its own column). BottomNav renders when `showNav`. The content box applies
`navigationBarsPadding()` only when neither exists, preserving the current
single-inset behaviour. The mini player callback is hoisted so `LetheRoot` can
pass `clearQueue` to close.

`LetheRoot` gains `onToggleFavourite: (String, Boolean) -> Unit` and
`onStopPlayback: () -> Unit`, both defaulted for tests. It passes the toggle to
`LetheNavHost`, which threads it into each screen's action bundle. The
`NowPlayingViewModel` already owns `LibraryRepository`, so it gains
`setFavourite(trackId, favourite)`; no new root ViewModel or repository is
introduced.

### 2. Now Playing

The screen keeps the fixed header, divider and bottom secondary actions. The
weighted middle becomes a single `SpacedColumn` inside `verticalScroll`:

```kotlin
@Composable
fun SpacedColumn(
    viewportHeight: Dp,
    minGap: Dp,
    maxGap: Dp,
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable () -> Unit,
)
```

It measures every child with an unbounded height, computes
`gap = (viewport - contentHeight) / (children - 1)` clamped to
`minGap..maxGap`, reports `height = max(viewport, contentHeight + gap * slots)`
and centres the block in the reported height. The artwork is the content width
minus 32 dp with a 96 dp floor and no height-based subtraction; the old
`maxHeight - 416.dp` reservation is deleted. If the measured content plus
minimum gaps exceeds the viewport, the column reports its natural height and
the scroll container handles overflow.

The title block becomes a `Row`: title and byline in a weighted `Column`, then a
48 dp `IconButton` with the heart (`now-playing-favourite`, content description
`favourite_add`/`favourite_remove`, primary tint when filled). The toggle calls
`actions.toggleFavourite(!track.favourite)`.

`SeekBar` keeps the Material3 `Slider` with a custom thumb and track. The thumb
is a 14 dp circle with no border. The track is a `Canvas` at 4 dp height:
inactive full-width rounded line, active line from 0 to the thumb centre, then a
20 dp rounded background gap centred on the thumb. The centre is
`thumbRadius + fraction * (width - thumbDiameter)`, not `fraction * width`.
The thumb composable is unchanged in size and colour.

`SecondaryPlaybackActions` drops the Share entry and uses
`Arrangement.SpaceEvenly` for the remaining Repeat, Queue and Tags actions.
`SecondaryAction` gains an optional `tint` and `stateDescription`. Repeat
resolves `RepeatMode` to `ic_repeat_off`, `ic_repeat_all` or `ic_repeat_one`,
always labels the action `now_playing_repeat` ("Repeat"), tints off with
`textSecondary` and the other states with `onSurface`, and exposes
`now_playing_repeat_off` / `_all` / `_one` as the state description.
`ic_repeat.xml`, `now_playing_share` and the dead share block are removed;
`ic_share.xml` stays for Year in Review.

### 3. Favourites

#### Data model

`TrackEntity` gains `val favourite: Boolean = false` at the end of the
constructor, after `downloadHash`, so existing named and positional calls keep
compiling. `Track` gains the same default at the end. `TrackEntity.toTrack`
copies it through. The Room entity stays the only storage; there is no separate
favourites table.

`MIGRATION_4_5` runs:

```sql
ALTER TABLE `tracks` ADD COLUMN `favourite` INTEGER NOT NULL DEFAULT 0
```

`LetheDatabase` moves to `version = 5`, `DatabaseModule` registers the
migration, and the exported `app/schemas/dev.benyamin.lethe.data.db.LetheDatabase/5.json`
is committed.

`TrackDao` adds:

```kotlin
@Query("""
    SELECT t.*,
        EXISTS(SELECT 1 FROM exclusions e WHERE e.trackId = t.id) AS isExcluded,
        (t.filePath = '') AS isMissing
    FROM tracks t
    WHERE t.deletedAt IS NULL AND t.favourite = 1
    ORDER BY t.title COLLATE NOCASE
""")
fun observeFavourites(): Flow<List<TrackRecord>>

@Query("SELECT COUNT(*) FROM tracks WHERE deletedAt IS NULL AND favourite = 1")
fun observeFavouriteCount(): Flow<Int>

@Query("""
    UPDATE tracks SET favourite = :favourite, updatedAt = :updatedAt, dirty = 1
    WHERE id = :id AND deletedAt IS NULL
""")
suspend fun setFavourite(id: String, favourite: Boolean, updatedAt: Long)

@Query("""
    SELECT id FROM tracks
    WHERE deletedAt IS NULL
        AND substr(relativePath, 1, length(:folder) + 1) = :folder || '/'
""")
suspend fun getIdsUnderFolder(folder: String): List<String>
```

`LibraryRepository` gains `Clock` (appended after `folderIndexer`), plus:

```kotlin
fun favourites(): Flow<List<Track>>
fun favouriteCount(): Flow<Int>
suspend fun setFavourite(trackId: String, favourite: Boolean)
```

`setFavourite` updates through the DAO on `Dispatchers.IO` with `clock.now()`.
It does not rebuild folders or touch playback. Because the queue and every list
observe Room, an open Now Playing and every visible heart update live.

#### Sync and server

`TrackPayload` gains `@SerialName("favourite") val favourite: Boolean = false`.
`MutationBuilder.trackPayload`, `MergeManager.toPayload`, `SyncApply`
(`applyRemoteTrack` and `toTrackEntity`) all carry it. `ConflictRepository`
adds a `favourite` field when the two values differ, using `"true"`/`"false"`
in the model; `ConflictDetailScreen` maps those to localised Yes/No.
`ConflictResolver.mergeTrack` honours a `FieldChoice` for `favourite`.
`ic_heart` state is not part of conflict resolution beyond choosing the field.

Server changes:

- `server/migrations/0002_favourites.sql`: add
  `favourite INTEGER NOT NULL DEFAULT 0` to `tracks`, then
  `UPDATE meta SET value = '2' WHERE key = 'schema_version'`.
- `server/src/db.rs`: `SCHEMA_VERSION = 2`.
- `server/src/models/sync.rs`: `#[serde(default)] pub favourite: bool` on
  `TrackPayload`; `MergePayload` continues to embed the full payload.
- `server/src/sync.rs`: `TRACK_SELECT`, `TrackRow`, `into_change`, `insert_track`
  and the update SQL/binds all include `favourite`.
- Server tests cover an upsert round trip, a merge, a schema-2 status/backup
  assertion, and the existing schema-1 restore path (read-only open does not
  migrate, so a v1 archive still validates and migrates on next start).

Rollout is server first. An old server ignores the unknown app field, stores
the track without it, and its next pull would apply `favourite = false`. The
app therefore requires the schema-2 image before favourites are enabled in
practice. No version handshake is added.

#### Backup

`ArchiveTrack` gains `val favourite: Boolean = false`,
`APP_DATA_VERSION` becomes 2, and `TrackEntity.toArchive` / `ArchiveTrack.toEntity`
map it. Older archives decode with false. `AppDataArchiveTest` asserts a
favourited track survives export/import and that a version-1 archive still
imports with false.

#### UI

- `SongRow` gains `favourite: Boolean` (from `track`), `onToggleFavourite: (() -> Unit)?`
  and renders a 48 dp `IconButton` after the duration, before `trailing` and the
  overflow menu, only when `selected == null` and the callback is non-null.
  Filled uses `ic_heart_filled` and `colors.primary`; empty uses `ic_heart` and
  `colors.textSecondary`. Test tag `favourite-${track.id}`; content description
  `favourite_add` or `favourite_remove`.
- `detailTrackItems` takes `onToggleFavourite`; each detail screen passes
  `actions.toggleFavourite`. Album, artist, genre and folder screens need no
  other change.
- `HomeTab` recently-added rows, `PlaylistScreen` rows and
  `SearchResultGroups` song rows pass the same callback. Search's
  `playSong` path is unchanged.
- `QueueScreen` adds a heart between duration and remove, calling
  `actions.toggleFavourite(item.track.favourite)`.
- `NowPlayingScreen` adds the heart beside the title as described in section 2.
- `FavouritesTab` is a new `LazyColumn` with `PlayShuffleRow` (Play and Shuffle),
  the empty state, and `SongRow` rows including all standard overflow actions.
  It ignores the Songs sort/filter.
- `LibraryUiState` gains `favourites: List<Track>` and `favouriteCount: Int`;
  `LibraryActions` gains `playFavourites: (Boolean) -> Unit` and
  `toggleFavourite: (String, Boolean) -> Unit`.
- `HomeTab` adds a Favourites panel between Continue and Playlists when
  `favouriteCount > 0`: section header, count using
  `R.plurals.library_song_count`, a Play all action and See all →
  `actions.selectTab(LibraryTab.Favourites)`.

New strings: `library_tab_favourites`, `library_section_favourites`,
`favourites_empty_title`, `favourites_empty_body`, `favourites_play_all`,
`favourites_see_all`, `favourite_add`, `favourite_remove`,
`mini_player_stop`, `now_playing_repeat_off`, `conflicts_field_favourite`,
`conflicts_value_yes`, `conflicts_value_no`. Remove `now_playing_share` and
`mini_player_queue` if unused.

### 4. Queue

`QueueScreen` removes the centred title row/back arrow and uses the Stats header
shape: a `Row` with 16 dp horizontal / 8 dp vertical padding, `headlineMedium`
title and a semantics heading. The overflow menu stays at the end. `QueueActions`
loses `close`; the NavHost route wiring drops it, and instrumented tests update
their construction. The route stays `queue`, now selected by the bottom bar.

### 5. Search

`LibraryScreen`'s header adds an `IconButton` (`library-search`) at the end with
`ic_nav_search` and `library_title`'s sibling content description
`nav_search`. The "L" tile is replaced by `LetheMark(Modifier.size(32.dp))`.
`LibraryActions.openSearch` remains and navigates to `Destination.Search.route`.
Search is removed from `topLevelDestinations`.

`SearchScreen` gains `onBack: () -> Unit` and a header row with a back
`IconButton` (`search-back`, content description `detail_back`) plus the
"Search" title. The field gets a `FocusRequester`; a
`rememberSaveable` opened-once flag triggers focus and
`LocalSoftwareKeyboardController.show()` only on the first composition of that
back-stack entry. Returning from a result keeps the query and results and does
not reopen the keyboard.

`NavigationTest` and `SearchUiTest` navigate through `library-search`; the old
`nav-search` test tag no longer exists.

### 6. Folder selection and counts

`FolderIndexer` switches from direct counts to subtree counts: for each track
directory, increment that directory and every ancestor. The `trackCount` on a
folder row is therefore the number of tracks under it, matching the subtree
selection.

`BulkEditViewModel` gains:

```kotlin
fun enterFolderSelection(folderPath: String)
fun toggleFolder(folderPath: String)
fun selectFolders(folderPaths: List<String>)
```

Each resolves `trackDao.getIdsUnderFolder(path)` on `Dispatchers.IO`, then:
- enter: `SelectionState(active = ids.isNotEmpty(), selectedIds = ids.toSet())`;
- toggle: if all ids are already selected, remove them; otherwise add them;
  an empty result ends selection;
- selectFolders: union every visible root folder's ids.

`SelectionActions` gains `enterFolderSelection`, `toggleFolder` and
`selectFolders`, defaulted to no-ops.

`FolderRow` gains `selected: Boolean? = null` (`null` means no selection mode)
and `onLongClick: (() -> Unit)? = null`, plus a selection checkbox treatment. It
uses `combinedClickable`; while a selection is active the parent passes
`onClick = { toggleFolder(path) }` and `selected = folderMarks[path]?.let { ids ->
ids.isNotEmpty() && ids.all { it in selection.selectedIds } } ?: false`. The
resolved subtree ids are cached in `BulkEditUiState.folderMarks` when a folder
is entered or toggled, so a row never issues its own query. `FoldersTab` and
`FolderScreen` pass the selection state, actions and marks.
`FoldersTab` adds `SelectionHeader` when active and `LibraryScreen` shows
`SelectionBar` for `Songs` or `Folders`.

The folder detail screen already shows a selection header/bar; only its
`FolderRow` subfolder items gain the subtree tap/long-press wiring.

### 7. Icons and branding

`ic_launcher_foreground.xml` and `ic_launcher_monochrome.xml` change their
group scale from `0.0675676` to `0.05405408` and translate to
`translateX=20.16214`, `translateY=20.89188` (the path is 1036 × 1003 units in a
108 × 108 viewport). `ic_splash_glyph.xml` is untouched. The Home header uses
`LetheMark(modifier = Modifier.size(32.dp))`; the tile/label box and its "L"
text are deleted. `LetheMark` already draws the blue tile and dark glyph.

### 8. Playback notification recovery

Media3's `DefaultMediaNotificationProvider` uses a stop `PendingIntent` as the
notification delete intent. `Player.stop()` leaves the playlist, position and
error intact, and the session suppresses the notification while idle and
dismissed. On `Application.ActivityLifecycleCallbacks.onActivityResumed`,
`PlaybackController` schedules a check on its existing scope: if the controller
is connected, `mediaItemCount > 0`, `currentMediaItem != null`,
`playerError == null` and `playbackState == Player.STATE_IDLE`, call
`prepare()` only. This re-posts the notification paused at the saved position
and clears the dismissed flag without starting audio.

The same predicate is a small internal function so it can be unit-tested
without a real Media3 session. `togglePlayPause()` checks
`connected.playbackState == Player.STATE_IDLE` and calls `prepare()` before
`play()`, so the mini-player button works after a dismissal. `clearQueue()`
already calls `stop()` and clears media items, so the close button leaves no
items for the reprepare check to resurrect.

## Risks + rollback

| Risk | Mitigation / rollback |
| --- | --- |
| Old server silently drops favourites. | Server image ships first and docs state the order. There is no fallback: upgrading the app before the server loses only the favourite flag on the next pull, not audio or tags. |
| Server schema 2 is forward-only; an older binary refuses a newer database. | Take a `lethe-server backup` before upgrading. Downgrading the server requires restoring that archive, not just swapping the image. |
| App DB v5 is unreadable by a v0.1.3 build. | The migration is additive. Rolling back the app requires installing a build that understands v5 or clearing app data; document this in `docs/server.md`/release notes. |
| Recursive folder counts change existing chip values. | Intended: the chip now matches subtree selection. No data migration needed; `FolderIndexer.rebuild()` regenerates. |
| Folder selection query is large on huge libraries. | One indexed prefix scan per tapped folder, off the main thread; `selectFolders` runs at most one query per visible root. |
| Notification re-posts while the user intentionally stopped. | Close clears the media items, so the idle+items condition is false. A real playback error also blocks reprepare. |
| Now Playing content still overflows on very large font scales. | `SpacedColumn` reports natural height and the existing scroll container handles it; verify at 200% font scale. |
| Search autofocus steals focus when returning from a result. | The opened-once `rememberSaveable` flag prevents refocus within the same back-stack entry. |
| Bottom-nav change breaks restored tab state. | Tabs persist by enum value, not ordinal; `LibraryTab.Favourites` is inserted before Albums and the tab test checks the order. |
| Launcher icon becomes too small in some launcher masks. | 20% is the user's explicit request; verify on the adaptive-icon preview and the phone launcher, and leave the splash unchanged. |

## Dependencies / ordering

1. **Data and schema first.** Room favourite column/migration, DAO/repository,
   then server schema v2 and the shared payload, then sync/conflict/backup.
   Server deployment precedes app deployment.
2. **Favourites UI** depends on the data and action plumbing.
3. **Navigation/search/queue/mini-player** depend on the shell changes but not
   on favourites; they can land in parallel once `LetheScaffold` is stable.
4. **Folder selection** depends on `BulkEditViewModel` and `SelectionActions`.
5. **Icon and notification** are independent and can land last.
6. **Docs** follow the implemented schema and navigation. The reference
   screenshots are intentionally deferred.

## Open questions

None. Every decision above is `decided` or explicitly flagged `assumed` (D57, D58).
