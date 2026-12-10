# Playback, Favourites and Navigation Refinements — Implementation Plan

**Spec:** [2026-12-10-playback-library-refinements-design.md](../specs/2026-12-10-playback-library-refinements-design.md)
**Date:** 2026-12-10
**Status:** Ready to execute

## How to use this plan

- One task = one logical commit. Do not squash tasks together; do not commit
  target code before its task's verification is understood.
- Server work (Tasks 1.2 and 1.3) must be deployed before an app build that
  writes favourites is used against it. The plan's commit order already puts
  the server first.
- Android compilation is offloaded. Use the existing GitHub Actions `CI`
  workflow for unit tests and lint, and `nightly.yml` for instrumented tests.
  Only run Gradle locally with the user's explicit approval, one heavy build at
  a time, and pin `ANDROID_SERIAL=emulator-5554` so the LAN TV is untouched.
- No version bump, signing change, tag or release. v0.1.3 keeps its test key.
- No new dependencies.

## Global constraints

- App ID `dev.benyamin.lethe`; Room version 5; server schema 2; HTTP API stays
  `v1`.
- Kotlin 4-space indent, Compose functions PascalCase, immutable UI state.
- Every user-visible string goes in `app/src/main/res/values/strings.xml`.
- Never log tokens, authorization headers or request bodies.
- No analytics, telemetry or crash-reporting SDK.
- The server image must be upgraded before the app; no version gating and no
  fallback.
- The approved design direction is `docs/mockups/decisions.md`; do not redesign
  the screens.
- Reference screenshots are deferred. Do not regenerate `docs/screenshots/` in
  this plan; add the release-checklist note instead.

## Phase 1 — Data and sync foundation

### Task 1.1 — Add favourites to Room and the library repository

**Files**
- `app/src/main/java/dev/benyamin/lethe/data/db/entity/TrackEntity.kt`
- `app/src/main/java/dev/benyamin/lethe/data/library/Track.kt`
- `app/src/main/java/dev/benyamin/lethe/data/db/dao/TrackDao.kt`
- `app/src/main/java/dev/benyamin/lethe/data/library/LibraryRepository.kt`
- `app/src/main/java/dev/benyamin/lethe/data/db/Migrations.kt`
- `app/src/main/java/dev/benyamin/lethe/data/db/LetheDatabase.kt`
- `app/src/main/java/dev/benyamin/lethe/data/db/DatabaseModule.kt`
- `app/schemas/dev.benyamin.lethe.data.db.LetheDatabase/5.json` (generated)
- `app/src/androidTest/java/dev/benyamin/lethe/db/MigrationTest.kt`
- `app/src/test/java/dev/benyamin/lethe/data/library/LibraryRepositoryTest.kt`
- `app/src/androidTest/java/dev/benyamin/lethe/perf/LibraryPerfTest.kt`
- `app/src/test/java/dev/benyamin/lethe/data/TestDaos.kt`

**Interfaces**
- `TrackEntity` appends `val favourite: Boolean = false` after `downloadHash`.
- `Track` appends `val favourite: Boolean = false` after `canExclude`; `TrackEntity.toTrack()` maps it.
- `TrackDao`:
  ```kotlin
  @Query("""SELECT t.*, EXISTS(SELECT 1 FROM exclusions e WHERE e.trackId = t.id) AS isExcluded, (t.filePath = '') AS isMissing FROM tracks t WHERE t.deletedAt IS NULL AND t.favourite = 1 ORDER BY t.title COLLATE NOCASE""")
  fun observeFavourites(): Flow<List<TrackRecord>>

  @Query("SELECT COUNT(*) FROM tracks WHERE deletedAt IS NULL AND favourite = 1")
  fun observeFavouriteCount(): Flow<Int>

  @Query("UPDATE tracks SET favourite = :favourite, updatedAt = :updatedAt, dirty = 1 WHERE id = :id AND deletedAt IS NULL")
  suspend fun setFavourite(id: String, favourite: Boolean, updatedAt: Long)
  ```
- `MIGRATION_4_5 = Migration(4, 5) { connection -> connection.execSQL("ALTER TABLE `tracks` ADD COLUMN `favourite` INTEGER NOT NULL DEFAULT 0") }`.
- `LetheDatabase` `version = 5`; `DatabaseModule.addMigrations(..., MIGRATION_3_4, MIGRATION_4_5)`.
- `LibraryRepository` constructor appends `private val clock: Clock` and adds:
  ```kotlin
  fun favourites(): Flow<List<Track>> = trackDao.observeFavourites().map { rows -> rows.map { it.toTrack() } }
  fun favouriteCount(): Flow<Int> = trackDao.observeFavouriteCount()
  suspend fun setFavourite(trackId: String, favourite: Boolean) = withContext(Dispatchers.IO) {
      trackDao.setFavourite(trackId, favourite, clock.now())
  }
  ```

**Steps**
1. Add the column and mapping. Keep the default at the end so existing calls compile.
2. Add the migration, bump the database version, register it, and let KSP regenerate `5.json`.
3. Add the DAO queries and repository methods. Update `LibraryRepositoryTest` and `LibraryPerfTest` constructor call sites with a fixed `Clock`.
4. Update `FakeTrackDao` if the new DAO methods are not defaulted; add test coverage for the new queries.
5. Update `MigrationTest`: import `MIGRATION_4_5`, include it in every builder, assert `PRAGMA user_version` is 5, and add a 4→5 test that inserts a track, migrates, and asserts `favourite` defaults to 0 and the other columns survive.
6. Add repository tests: favourites sorted by title, count excludes deleted tracks, `setFavourite` marks `dirty = 1` and advances `updatedAt`.

**Verification**
- `git status --short app/schemas` shows the new `5.json` and no edits to `1.json`–`4.json`.
- `./gradlew :app:testDebugUnitTest --tests "dev.benyamin.lethe.data.library.LibraryRepositoryTest"` → `BUILD SUCCESSFUL`.
- On the approved emulator:
  `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.benyamin.lethe.db.MigrationTest`
  → all tests pass; version 5; the new column exists with default 0.

**Commit**
`feat(data): add track favourites to Room`

### Task 1.2 — Add the favourite field and schema v2 to the server

**Files**
- `server/migrations/0002_favourites.sql` (new)
- `server/src/db.rs`
- `server/src/models/sync.rs`
- `server/src/sync.rs`
- `server/tests/sync.rs`
- `server/tests/backup.rs`

**Interfaces**
- Migration 0002:
  ```sql
  ALTER TABLE tracks ADD COLUMN favourite INTEGER NOT NULL DEFAULT 0;
  UPDATE meta SET value = '2' WHERE key = 'schema_version';
  ```
- `SCHEMA_VERSION = 2`.
- `TrackPayload` adds `#[serde(default)] pub favourite: bool`.
- `TRACK_SELECT` adds `favourite` after `artwork_hash`.
- `TrackRow` adds `favourite: bool`; `into_change` copies it.
- `insert_track` adds `favourite` to the column list, one more `?`, and a bind.
- The `upsert_track` update SQL adds `favourite = ?` and a bind.
- `merge_track`'s survivor update SQL adds `favourite = ?` and a bind.

**Steps**
1. Write the migration and bump the constant. Keep `serde(default)` so app builds without the field still apply.
2. Update the read path and both write paths. Field order must match the SQL column order.
3. Update the `track_payload` test helper to include `"favourite": false`; add a test that upserts `true`, pulls it back, merges a second track with `true`, and asserts both payloads carry it.
4. Update `server/tests/backup.rs` schema assertions from 1 to 2. Keep the existing schema-1 restore test path intact.
5. Confirm an old payload without `favourite` still deserialises.

**Verification**
- `cargo fmt --check --manifest-path server/Cargo.toml` → no output.
- `cargo clippy --manifest-path server/Cargo.toml --all-targets -- -D warnings` → clean.
- `cargo test --manifest-path server/Cargo.toml` → all tests pass, including the new favourite round trip and schema-2 backup assertions.
- Apply migration 0001 then 0002 to a scratch SQLite file and confirm `meta.schema_version = '2'` and the column exists.

**Commit**
`feat(server): add favourite track field and schema v2`

### Task 1.3 — Carry favourites through sync, conflicts and app-data backup

**Files**
- `app/src/main/java/dev/benyamin/lethe/data/sync/SyncModels.kt`
- `app/src/main/java/dev/benyamin/lethe/data/sync/MutationBuilder.kt`
- `app/src/main/java/dev/benyamin/lethe/data/sync/SyncApply.kt`
- `app/src/main/java/dev/benyamin/lethe/data/library/MergeManager.kt`
- `app/src/main/java/dev/benyamin/lethe/data/sync/ConflictRepository.kt`
- `app/src/main/java/dev/benyamin/lethe/data/sync/ConflictResolver.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/conflicts/ConflictDetailScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/data/backup/ArchiveModels.kt`
- `app/src/main/java/dev/benyamin/lethe/data/backup/AppDataArchive.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/dev/benyamin/lethe/data/sync/SyncEngineTest.kt`
- `app/src/test/java/dev/benyamin/lethe/data/sync/ConflictResolverTest.kt`
- `app/src/test/java/dev/benyamin/lethe/data/backup/AppDataArchiveTest.kt`

**Interfaces**
- `TrackPayload` appends `@SerialName("favourite") val favourite: Boolean = false`.
- `MutationBuilder.trackPayload` passes `favourite = track.favourite`; `MergeManager.toPayload` does the same.
- `SyncApply.applyRemoteTrack` copies `favourite = payload.favourite`; `toTrackEntity` does the same.
- `ConflictRepository.trackFields` adds:
  `add("favourite", mine.favourite.toString(), server.favourite.toString())`.
- `ConflictResolver.mergeTrack` adds
  `favourite = if ("favourite".serverChosen()) server.favourite else mine.favourite`.
- `ConflictDetailScreen.fieldLabel` maps `"favourite"` to `conflicts_field_favourite`; its value display maps `"true"`/`"false"` to `conflicts_value_yes`/`conflicts_value_no`.
- `ArchiveTrack` appends `val favourite: Boolean = false`; `APP_DATA_VERSION = 2`.
- `AppDataArchive.readContents` accepts `manifest.version in 1..APP_DATA_VERSION` instead of requiring exact equality. Versions newer than 2 still reject as corrupt.
- `TrackEntity.toArchive` and `ArchiveTrack.toEntity` map `favourite`.

**Steps**
1. Add the payload field and every producer/consumer. Search for all `TrackPayload(` constructors to ensure none are missed.
2. Add the conflict field and display mapping.
3. Bump the archive version, accept v1 archives, and map the field both ways.
4. Add strings `conflicts_field_favourite` ("Favourite"), `conflicts_value_yes` ("Yes"), `conflicts_value_no` ("No").
5. Update tests:
   - `SyncEngineTest`: a local favourite push includes `"favourite": true`; a remote change applies it.
   - `ConflictResolverTest`: differing favourite appears in fields and choosing server/mine updates the merged payload.
   - `AppDataArchiveTest`: v2 export/import keeps a favourite; a v1 archive with no field imports as false; a v3 version is rejected.

**Verification**
- `./gradlew :app:testDebugUnitTest --tests "dev.benyamin.lethe.data.sync.SyncEngineTest" --tests "dev.benyamin.lethe.data.sync.ConflictResolverTest" --tests "dev.benyamin.lethe.data.backup.AppDataArchiveTest"` → `BUILD SUCCESSFUL`.
- `cargo test --manifest-path server/Cargo.toml` still passes after the payload change.

**Commit**
`feat(sync): sync favourites and include them in backups`

## Phase 2 — Favourites UI

### Task 2.1 — Add heart actions to every song surface

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/nowplaying/NowPlayingViewModel.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/nowplaying/NowPlayingScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/LetheApp.kt`
- `app/src/main/java/dev/benyamin/lethe/navigation/LetheNavHost.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/components/SongRow.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/detail/DetailTrackList.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/detail/DetailActions.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/detail/AlbumScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/detail/ArtistScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/detail/GenreScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/detail/FolderScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/LibraryViewModel.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/HomeTab.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/SongsTab.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/playlist/PlaylistViewModel.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/playlist/PlaylistScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/search/SearchViewModel.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/search/SearchResultGroups.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/queue/QueueActions.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/queue/QueueScreen.kt`
- `app/src/main/res/drawable/ic_heart.xml` (new)
- `app/src/main/res/drawable/ic_heart_filled.xml` (new)
- `app/src/main/res/values/strings.xml`
- `app/src/androidTest/java/dev/benyamin/lethe/ui/FavouritesUiTest.kt` (new)

**Interfaces**
- `NowPlayingViewModel.setFavourite(trackId: String, favourite: Boolean)` delegates to `libraryRepository.setFavourite` on `viewModelScope`.
- `LetheRoot` and `LetheNavHost` gain
  `onToggleFavourite: (String, Boolean) -> Unit = { _, _ -> }`.
- `NowPlayingActions` appends `val toggleFavourite: (Boolean) -> Unit = {}`;
  `NowPlayingScreen` calls `actions.toggleFavourite(!track.favourite)`.
- `SongRow` appends `onToggleFavourite: (() -> Unit)? = null`. Render the heart only when `selected == null` and the callback exists, after the duration and before `trailing`/overflow. Tag `favourite-${track.id}`. Every caller passes `{ actions.toggleFavourite(track.id, !track.favourite) }` (or the equivalent local action).
- `detailTrackItems` appends `onToggleFavourite: (String, Boolean) -> Unit = { _, _ -> }`; every detail screen passes `actions.toggleFavourite`. `DetailActions` appends `val toggleFavourite: (String, Boolean) -> Unit = { _, _ -> }`.
- `LibraryActions` appends `val toggleFavourite: (String, Boolean) -> Unit = { _, _ -> }`.
- `PlaylistActions` appends the same default.
- `SearchActions` appends the same default; `SearchResultGroups` passes it to `SongRow`.
- `QueueActions` appends `val toggleFavourite: (String, Boolean) -> Unit = { _, _ -> }`; `QueueScreen` passes `{ favourite -> actions.toggleFavourite(item.track.id, favourite) }`.
- `LetheApp` passes `onToggleFavourite = playbackViewModel::setFavourite`.
- Heart icons: outline `ic_heart` and filled `ic_heart_filled`, 24 dp viewport, tint set by the call site.

**Steps**
1. Add the ViewModel method and thread the root callback through `LetheRoot` and `LetheNavHost`.
2. Add the heart to `SongRow` and pass the callback from every list: Home recent, Songs, Favourites (the tab arrives in Task 2.2), detail lists, playlist, search, queue.
3. Add the Now Playing heart beside the title row with `now-playing-favourite`; content description switches between `favourite_add` and `favourite_remove`; filled tint is `colors.primary`.
4. Add strings `favourite_add` ("Add to favourites") and `favourite_remove` ("Remove from favourites").
5. Write `FavouritesUiTest`:
   - seed one track, open Now Playing, toggle the heart, assert the Room row is `favourite = true`, `dirty = 1`, and the icon/content description changed;
   - open Songs, toggle the row heart, assert the same;
   - enter selection, assert `favourite-<id>` does not exist;
   - open the queue and assert its heart toggles.

**Verification**
- `./gradlew :app:testDebugUnitTest` → passes.
- On the approved emulator: `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.benyamin.lethe.ui.FavouritesUiTest` → all four cases pass.
- `./gradlew :app:lintDebug` → no new errors.

**Commit**
`feat(favourites): add heart actions across rows and Now Playing`

### Task 2.2 — Add the Favourites tab

**Files**
- `app/src/main/java/dev/benyamin/lethe/navigation/Destinations.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/LibraryViewModel.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/LibraryTabBar.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/LibraryScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/FavouritesTab.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/navigation/LetheNavHost.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/androidTest/java/dev/benyamin/lethe/ui/LibraryTabsTest.kt`
- `app/src/androidTest/java/dev/benyamin/lethe/ui/FavouritesUiTest.kt`

**Interfaces**
- `enum class LibraryTab { Home, Songs, Favourites, Albums, Artists, Genres, Playlists, Folders }`.
- `LibraryUiState` appends `val favourites: List<Track> = emptyList()` and
  `val favouriteCount: Int = 0`.
- `LibraryActions` appends `val playFavourites: (shuffle: Boolean) -> Unit = {}`.
- `LibraryViewModel` combines `libraryRepository.favourites()` and
  `libraryRepository.favouriteCount()` into the state and implements
  `playFavourites(shuffle)` with `playbackController.playTracks(ids, 0, shuffle)`.
- `FavouritesTab(state, actions, modifier, selection, selectionActions)`:
  `Column` → optional `SelectionHeader`; when non-empty,
  `PlayShuffleRow(onPlay = { actions.playFavourites(false) }, onShuffle = { actions.playFavourites(true) })`;
  `LazyColumn` of `SongRow` with `favourite-*` hearts and the same
  merge/delete/remove/download callbacks as Songs; empty state uses
  `favourites_empty_title` / `favourites_empty_body`.
- `LibraryScreen` routes `LibraryTab.Favourites` and includes Favourites in the
  bottom `SelectionBar` condition (`Songs` or `Favourites`).

**Steps**
1. Insert the enum value after Songs and add the tab label mapping.
2. Add the state/action plumbing and the new tab composable. Use `detailTrackItems`? No: a plain `SongRow` list is enough and keeps Favourites independent of detail headers.
3. Wire the tab in `LibraryScreen` and the NavHost actions (`playFavourites`, `toggleFavourite`, existing row actions).
4. Add strings `library_tab_favourites` ("Favourites"),
   `favourites_empty_title`, `favourites_empty_body`,
   `favourites_play_all` ("Play all"), `favourites_see_all` ("See all").
5. Update `LibraryTabsTest`: the tabs read Home, Songs, Favourites, Albums, Artists, Genres, Playlists, Folders; an empty Favourites tab shows the empty copy; after favouriting a seeded track the row appears sorted by title; Play starts the queue.
6. Add a Favourites case to `FavouritesUiTest` for the list and heart removal.

**Verification**
- `./gradlew :app:testDebugUnitTest` → passes.
- Instrumented `LibraryTabsTest` and `FavouritesUiTest` → pass. Confirm the tab order and that a restored `Songs`/`Favourites` selection survives process recreation (the existing saved-state test covers the mechanism; add the Favourites value).

**Commit**
`feat(library): add the Favourites tab`

### Task 2.3 — Add the Home Favourites panel

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/library/HomeTab.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/LibraryViewModel.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/androidTest/java/dev/benyamin/lethe/ui/LibraryTabsTest.kt`
- `app/src/androidTest/java/dev/benyamin/lethe/ui/FavouritesUiTest.kt`

**Interfaces**
- Home reads `state.favouriteCount` from Task 2.2 directly; `HomeUiState` does not change.
- Panel placement: after the Continue section, before the Playlists section.
- Panel contents: `SectionHeader(title = library_section_favourites,
  actionLabel = favourites_see_all, actionTag = "home-favourites-see-all",
  onAction = { actions.selectTab(LibraryTab.Favourites) })`; a row with the
  song-count plural and a `favourites_play_all` button calling
  `actions.playFavourites(false)`.
- Panel renders only when `state.favouriteCount > 0`.

**Steps**
1. Add `library_section_favourites` ("Favourites").
2. Insert the panel between Continue and Playlists. Keep the existing spacing.
3. Add tests: with zero favourites the panel tag is absent; after favouriting one track it appears with `1 song`; See all selects the Favourites tab; Play all starts the queue with the title order.
4. Add a test tag `home-favourites` for the panel and `home-favourites-play` for the button.

**Verification**
- `./gradlew :app:testDebugUnitTest` → passes.
- Instrumented `FavouritesUiTest` Home cases → pass.

**Commit**
`feat(home): add a favourites panel`

## Phase 3 — Shell, navigation and playback surfaces

### Task 3.1 — Show the mini player on detail routes and add close

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/LetheScaffold.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/LetheApp.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/components/MiniPlayer.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/nowplaying/NowPlayingViewModel.kt`
- `app/src/main/java/dev/benyamin/lethe/navigation/LetheNavHost.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/dev/benyamin/lethe/ui/ScaffoldVisibilityTest.kt` (new)
- `app/src/androidTest/java/dev/benyamin/lethe/ui/PlaybackUiTest.kt`
- `app/src/androidTest/java/dev/benyamin/lethe/NavigationTest.kt`

**Interfaces**
- `LetheScaffold` gains `miniPlayerVisible: Boolean = false` and computes:
  ```kotlin
  internal fun shouldShowMiniPlayer(route: String?, selectionActive: Boolean, hasTrack: Boolean): Boolean
  internal fun shouldShowBottomNav(route: String?, selectionActive: Boolean): Boolean
  ```
  `shouldShowMiniPlayer` is false for `now-playing`, `queue`,
  `tag-editor/{trackId}`, `onboarding`, false while selecting, and requires a
  track. `shouldShowBottomNav` is true only on top-level routes and not while
  selecting.
- Bottom bar composition: `if (showCard || showNav) Column { if (showCard) Box(Modifier.then(if (showNav) Modifier else Modifier.navigationBarsPadding())) { miniPlayer() }; if (showNav) BottomNav(...) }`.
- The content box applies `navigationBarsPadding()` only when neither bar is shown.
- `MiniPlayer(state, onOpen, onPlayPause, onClose, modifier)`: remove
  `onOpenQueue`; replace the queue button with a close `IconButton`
  (`mini-player-stop`, `ic_close`, content description `mini_player_stop`).
- `NowPlayingViewModel.clearQueue()` delegates to `playbackController.clearQueue()`.
- `LetheRoot` gains `onStopPlayback: () -> Unit = {}` and passes it to
  `MiniPlayer(onClose = onStopPlayback)`; `LetheApp` passes
  `playbackViewModel::clearQueue`.
- `LetheRoot` passes `miniPlayerVisible = playbackState.track != null`.

**Steps**
1. Extract the two visibility predicates and unit-test every route, plus the
   selection and no-track cases.
2. Restructure `LetheScaffold`'s bottom bar and content padding as above.
3. Change `MiniPlayer`'s button set and add the `mini_player_stop` string.
4. Add `clearQueue` to the ViewModel and wire `onStopPlayback`.
5. Update `PlaybackUiTest`'s mini-player test: close is clicked, `onClose`
   increments, and the queue button no longer exists. Update `LetheRoot` calls
   for the new default parameter (no call-site changes should be needed because
   it is defaulted).
6. Add a `NavigationTest` case with a fake `playbackState`: Library shows the
   card, tapping it opens Now Playing where the card disappears; Settings shows
   it; Queue/Tag editor/Onboarding are covered by the unit predicate.

**Verification**
- `./gradlew :app:testDebugUnitTest --tests "dev.benyamin.lethe.ui.ScaffoldVisibilityTest"` → passes.
- Instrumented `PlaybackUiTest` and `NavigationTest` → pass.
- Manual on an approved device: open an album/playlist/settings page and confirm the card sits above the gesture inset; close it and confirm the notification disappears and the queue is empty.

**Commit**
`feat(player): show the mini player on detail routes and add close`

### Task 3.2 — Open Search from the Library header

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/library/LibraryScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/search/SearchScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/navigation/LetheNavHost.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/androidTest/java/dev/benyamin/lethe/NavigationTest.kt`
- `app/src/androidTest/java/dev/benyamin/lethe/ui/SearchUiTest.kt`
- `app/src/androidTest/java/dev/benyamin/lethe/a11y/AccessibilityTest.kt`

**Interfaces**
- `LibraryScreen` header adds an `IconButton` at the end:
  `testTag("library-search")`, `ic_nav_search`, content description
  `R.string.nav_search`, calling `actions.openSearch`.
- `SearchScreen` gains `onBack: () -> Unit = {}`. Its header becomes a `Row`
  with a back `IconButton` (`search-back`, `ic_back`, content description
  `detail_back`) and the existing title in a weighted `Text`.
- The search field gets a `FocusRequester`; a `rememberSaveable` boolean gates
  a `LaunchedEffect(Unit)` that requests focus and calls
  `LocalSoftwareKeyboardController.current?.show()` exactly once per back-stack
  entry.
- The NavHost passes `onBack = { navController.popBackStack() }`.
- Search stays at `Destination.Search.route`; Task 3.3 removes it from the
  bottom destination list after the header entry exists.

**Steps**
1. Add the header button without changing the existing mark (Task 6.1 replaces the mark).
2. Add the back arrow and one-time focus.
3. Update `NavigationTest` and `SearchUiTest` to click `library-search`; assert the back arrow returns to Library; assert that reopening Search after a result does not reopen the keyboard (focus assertion on the field's `isFocused` is enough; the IME itself is not asserted).
4. Update `AccessibilityTest`'s `SearchScreen` call with `onBack = {}`.

**Verification**
- `./gradlew :app:testDebugUnitTest` → passes.
- Instrumented `SearchUiTest`, `NavigationTest` → pass. The field is focused on first open and not focused after returning from a result.
- `./gradlew :app:lintDebug` → no new errors.

**Commit**
`feat(search): open search from the library header`

### Task 3.3 — Make Queue a top-level destination

**Files**
- `app/src/main/java/dev/benyamin/lethe/navigation/Destinations.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/components/BottomNav.kt`
- `app/src/main/res/drawable/ic_nav_queue.xml` (new)
- `app/src/main/java/dev/benyamin/lethe/ui/queue/QueueScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/queue/QueueActions.kt`
- `app/src/main/java/dev/benyamin/lethe/navigation/LetheNavHost.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/androidTest/java/dev/benyamin/lethe/NavigationTest.kt`
- `app/src/androidTest/java/dev/benyamin/lethe/ui/QueueActionsTest.kt`
- `app/src/androidTest/java/dev/benyamin/lethe/ui/PlaybackUiTest.kt`
- `app/src/androidTest/java/dev/benyamin/lethe/a11y/AccessibilityTest.kt`

**Interfaces**
- `topLevelDestinations = listOf(Library, Queue, Stats, Settings)`; Search removed.
- `BottomNav.label()` adds `Destination.Queue -> R.string.nav_queue`; `icon()`
  adds `Destination.Queue -> R.drawable.ic_nav_queue`.
- `ic_nav_queue.xml`: 24 dp viewport, 1.8 dp rounded stroke, same visual weight
  as the other nav icons; a three-line queue glyph, not the filled detail icon.
- `QueueScreen` header: `Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))`,
  `Text(queue_title, headlineMedium, weight(1f), semantics { heading() })`, then
  the existing overflow `IconButton`. Remove the back arrow and its test tag.
- `QueueActions` removes `close`; all constructors and the NavHost wiring drop it.
- Remove `queue_back` from strings if nothing else uses it. Keep `nav_search`,
  which the header button uses as its content description.

**Steps**
1. Add the new nav icon and the Queue branches.
2. Replace the Queue header and remove the close action.
3. Update the destination list. Standard bottom-nav navigation already uses
   `popUpTo(start) { saveState = true }`, `launchSingleTop` and `restoreState`.
4. Update tests: `nav-queue` opens `queue-screen`; Queue has no back button;
   `nav-search` no longer exists; `QueueActions` constructors drop `close`.
5. `NavigationTest` now checks Library, Queue, Stats, Settings in order.

**Verification**
- `./gradlew :app:testDebugUnitTest` → passes.
- Instrumented `NavigationTest`, `QueueActionsTest`, `PlaybackUiTest` → pass.
- Manual: Queue shows the bottom bar with Queue selected, no mini player, and
  system back returns to the previous tab.

**Commit**
`feat(nav): make Queue a top-level destination`

### Task 3.4 — Restore the playback notification after dismissal

**Files**
- `app/src/main/java/dev/benyamin/lethe/playback/PlaybackController.kt`
- `app/src/test/java/dev/benyamin/lethe/playback/PlaybackControllerTest.kt` (new)

**Interfaces**
- Internal predicate:
  ```kotlin
  internal fun shouldReprepareForNotification(
      connected: Boolean,
      playbackState: Int,
      mediaItemCount: Int,
      hasCurrentItem: Boolean,
      hasError: Boolean,
  ): Boolean
  ```
  True only when `connected && playbackState == Player.STATE_IDLE && mediaItemCount > 0 && hasCurrentItem && !hasError`.
- `onActivityResumed`: after storing the activity, `scope.launch { maybeReprepareNotification() }`.
- `maybeReprepareNotification()` reads the controller and calls `prepare()` when the predicate is true; it never calls `play()`.
- `togglePlayPause()`: if the controller's `playbackState == Player.STATE_IDLE`, call `prepare()` before `play()`.

**Steps**
1. Add the predicate and unit-test every branch with `Player.STATE_IDLE`, `STATE_READY`, zero items, missing current item and an error.
2. Hook the predicate into `onActivityResumed`; keep it off the main thread and guard against a null/disconnected controller.
3. Update `togglePlayPause`.
4. Add a controller test or a focused unit test for the prepare-before-play decision if the real Media3 controller cannot be faked; do not add a flaky notification integration test.

**Verification**
- `./gradlew :app:testDebugUnitTest --tests "dev.benyamin.lethe.playback.*"` → passes.
- Manual on an approved device: play a track, swipe the notification away, background and foreground the app. The notification returns paused at the same position; the mini-player play button resumes. With the queue cleared, foregrounding does not re-post anything.

**Commit**
`fix(playback): restore the notification after dismissal`

## Phase 4 — Now Playing polish

### Task 4.1 — Use the available height with capped section gaps

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/components/SpacedColumn.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/ui/nowplaying/NowPlayingScreen.kt`
- `app/src/test/java/dev/benyamin/lethe/ui/components/SpacedColumnTest.kt` (new)
- `app/src/androidTest/java/dev/benyamin/lethe/ui/PlaybackUiTest.kt`

**Interfaces**
- `SpacedColumn(viewportHeight: Dp, minGap: Dp, maxGap: Dp, modifier, horizontalAlignment, content)`.
- Pure gap helper:
  ```kotlin
  internal fun sectionGapPx(viewportPx: Int, contentPx: Int, children: Int, minGapPx: Int, maxGapPx: Int): Int
  ```
  `children <= 1` → 0; otherwise
  `((viewport - content) / (children - 1)).coerceIn(minGapPx, maxGapPx)`.
- Now Playing middle: `BoxWithConstraints(Modifier.weight(1f))` →
  `SpacedColumn(viewportHeight = maxHeight, minGap = 12.dp, maxGap = 32.dp)` inside
  `Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp)`.
- Artwork size: `(maxWidth - 32.dp).coerceAtLeast(96.dp)`; delete the
  `maxHeight - 416.dp` subtraction.
- Children order: artwork, title/byline row (with heart from Task 2.1), seek,
  playback mode, transport.

**Steps**
1. Implement `SpacedColumn` with a `Layout`: measure children with unbounded
   height, compute the gap, report `max(viewport, content + gaps)`, centre the
   block vertically.
2. Replace the Now Playing `Column` spacing with `SpacedColumn`.
3. Unit-test the gap helper: plenty of room (32 cap), tight room (12 floor),
   overflow (min gap and natural height), one child (0).
4. Update `PlaybackUiTest`'s short-screen test to assert the content scrolls
   and every control is reachable.

**Verification**
- `./gradlew :app:testDebugUnitTest --tests "dev.benyamin.lethe.ui.components.SpacedColumnTest"` → passes.
- Instrumented `PlaybackUiTest` → passes at 360×640 and at 200% font scale.
- Manual: Light/Dark/OLED Now Playing shows no dead block; the sections breathe
  by at most 32 dp and the content is centred.

**Commit**
`feat(now-playing): use available height with capped section gaps`

### Task 4.2 — Remove the seek thumb ring and cut a clean track gap

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/nowplaying/NowPlayingScreen.kt`
- `app/src/test/java/dev/benyamin/lethe/ui/nowplaying/SeekBarGeometryTest.kt` (new)
- `app/src/androidTest/java/dev/benyamin/lethe/ui/PlaybackUiTest.kt`

**Interfaces**
- Thumb: 14 dp circle, no `.border(...)`.
- Track: 4 dp `Canvas`; draw the inactive rounded line across the full width,
  the active line from 0 to the thumb centre, then a 20 dp background-coloured
  rounded gap centred on the thumb.
- Pure helper:
  ```kotlin
  internal fun thumbCenterPx(fraction: Float, widthPx: Float, thumbDiameterPx: Float): Float =
      thumbDiameterPx / 2f + fraction.coerceIn(0f, 1f) * (widthPx - thumbDiameterPx)
  ```
- `SeekBar` keeps its `now-playing-seek` tag, semantics and seek callback.

**Steps**
1. Delete the border from the thumb.
2. Replace the `Box` track with the `Canvas` drawing above.
3. Unit-test `thumbCenterPx` at 0, 0.5 and 1 and for a width smaller than the
   thumb.
4. Keep the existing seek interaction test; add a semantics assertion that the
   slider still reports the duration.

**Verification**
- `./gradlew :app:testDebugUnitTest --tests "dev.benyamin.lethe.ui.nowplaying.SeekBarGeometryTest"` → passes.
- Instrumented `PlaybackUiTest` seek case → passes.
- Manual: inspect the thumb at 0%, 50% and 100% in all three themes at 1x and
  1.5x density; no ring, no clipped orbit, clean 20 dp interruption.

**Commit**
`fix(now-playing): remove the seek thumb ring`

### Task 4.3 — Show repeat state in the icon and remove Share

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/components/PlaybackControls.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/nowplaying/NowPlayingScreen.kt`
- `app/src/main/res/drawable/ic_repeat_off.xml` (new)
- `app/src/main/res/drawable/ic_repeat_all.xml` (new)
- `app/src/main/res/drawable/ic_repeat_one.xml` (new)
- `app/src/main/res/drawable/ic_repeat.xml` (delete)
- `app/src/main/res/values/strings.xml`
- `app/src/androidTest/java/dev/benyamin/lethe/ui/PlaybackUiTest.kt`
- `app/src/androidTest/java/dev/benyamin/lethe/a11y/AccessibilityTest.kt`

**Interfaces**
- `SecondaryPlaybackActions` drops the Share block and uses
  `Arrangement.SpaceEvenly` for Repeat, Queue and Tags.
- `SecondaryAction` gains `tint: Color? = null` (resolved to
  `colors.textSecondary` inside) and
  `stateDescription: String? = null`; it applies `stateDescription` via
  `Modifier.semantics`.
- Repeat icon mapping: Off → `ic_repeat_off`, All → `ic_repeat_all`,
  One → `ic_repeat_one`; label always `now_playing_repeat`; tint
  `textSecondary` for Off and `onSurface` for All/One; state description
  `now_playing_repeat_off` / `_all` / `_one`.
- Remove `now_playing_share` and the dead share action. Keep `ic_share.xml`
  for Year in Review.

**Steps**
1. Draw three 24 dp icons in the existing stroke language: Off is a muted
   repeat loop with a diagonal break; All is the closed loop; One is the loop
   with a centered "1".
2. Update the action row and the repeat mapping.
3. Add `now_playing_repeat_off` ("Repeat off").
4. Update `PlaybackUiTest`: clicking `now-playing-repeat` cycles Off → All →
   One; the visible text stays "Repeat"; assert the state description changes.
   Remove the "Repeat all" text assertion. Assert `now-playing-share` does not
   exist.
5. Update `AccessibilityTest` if it enumerates secondary actions.

**Verification**
- `./gradlew :app:testDebugUnitTest` → passes.
- Instrumented `PlaybackUiTest` repeat cases → pass.
- Manual: the three icons are visually distinct at 24 dp, the row has three
  evenly spaced actions, and the Year in Review share still works.

**Commit**
`feat(now-playing): show repeat state in the icon`

## Phase 5 — Folder selection

### Task 5.1 — Add recursive counts and subtree selection

**Files**
- `app/src/main/java/dev/benyamin/lethe/data/db/dao/TrackDao.kt`
- `app/src/main/java/dev/benyamin/lethe/data/library/FolderIndexer.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/tags/BulkEditViewModel.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/SelectionState.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/LetheApp.kt`
- `app/src/test/java/dev/benyamin/lethe/data/library/FolderIndexerTest.kt`
- `app/src/test/java/dev/benyamin/lethe/ui/library/SelectionStateTest.kt` (new)
- `app/src/test/java/dev/benyamin/lethe/data/TestDaos.kt`

**Interfaces**
- `TrackDao.getIdsUnderFolder(folder: String): List<String>`:
  ```sql
  SELECT id FROM tracks
  WHERE deletedAt IS NULL
      AND substr(relativePath, 1, length(:folder) + 1) = :folder || '/'
  ```
- `FolderIndexer`: for each track directory, increment the directory and every
  ancestor; `trackCount` is the subtree count. Update the KDoc.
- `SelectionState` pure helper:
  ```kotlin
  internal fun SelectionState.toggleIds(ids: Set<String>): SelectionState
  ```
  If all `ids` are selected, remove them; otherwise add them; an empty result
  returns `SelectionState()`.
- `BulkEditViewModel`:
  ```kotlin
  fun enterFolderSelection(folderPath: String)
  fun toggleFolder(folderPath: String)
  fun selectFolders(folderPaths: List<String>)
  ```
  Resolve on `Dispatchers.IO`, ignore empty results, and cache resolved ids in
  `BulkEditUiState.folderMarks: Map<String, Set<String>>`. Clear the marks in
  `clearSelection()`.
- `SelectionActions` appends `enterFolderSelection`, `toggleFolder` and
  `selectFolders`, defaulted to `{}` / `{ _, _ -> }`.
- `LetheApp` wires them to the ViewModel.

**Steps**
1. Add the DAO query and update `FakeTrackDao`.
2. Change the indexer to accumulate subtree counts. Update
   `FolderIndexerTest`: `Root = 4`, `Root/A = 2`, `Root/B = 1`, `Root/B/C = 1`.
3. Add `toggleIds` and unit-test add, remove, partial overlap and empty result.
4. Add the three ViewModel methods, `folderMarks`, and IO dispatch. Use
   `toggleIds` for `toggleFolder`.
5. Wire the selection actions in `LetheApp`.

**Verification**
- `./gradlew :app:testDebugUnitTest --tests "dev.benyamin.lethe.data.library.FolderIndexerTest" --tests "dev.benyamin.lethe.ui.library.SelectionStateTest"` → passes.
- `./gradlew :app:lintDebug` → no new errors.

**Commit**
`feat(folders): select whole subtrees and count recursively`

### Task 5.2 — Add folder-row selection UI

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/components/FolderRow.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/FoldersTab.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/LibraryScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/detail/FolderScreen.kt`
- `app/src/androidTest/java/dev/benyamin/lethe/ui/BulkEditTest.kt`
- `app/src/androidTest/java/dev/benyamin/lethe/ui/DetailPagesTest.kt`

**Interfaces**
- `FolderRow` gains `selected: Boolean? = null` and
  `onLongClick: (() -> Unit)? = null`; `null` means selection is inactive.
  Uses `combinedClickable`; when `selected != null`, shows
  `SelectionCheckbox(selected)` before the artwork and keeps the count chip.
- `FoldersTab` gains `selection`, `selectionActions` and
  `folderMarks: Map<String, Set<String>> = emptyMap()`. It renders
  `SelectionHeader` when active; `onSelectAll` calls
  `selectionActions.selectFolders(folders.map { it.path })`. On each row:
  `onClick = { if (selection.active) selectionActions.toggleFolder(path) else onOpen(path) }`,
  `onLongClick = { selectionActions.enterFolderSelection(path) }`,
  `selected = if (selection.active) folderMarks[path]?.let { ids -> ids.isNotEmpty() && ids.all { it in selection.selectedIds } } ?: false else null`.
- `FolderScreen` subfolder rows use the same tap/long-press logic and
  `folderMarks` state.
- `LibraryScreen` gains
  `folderMarks: Map<String, Set<String>> = emptyMap()` and passes it down;
  `LetheNavHost` gains the same parameter and passes it to `LibraryScreen` and
  `FolderScreen`; `LetheRoot` supplies `bulkState.folderMarks`.
- `LibraryScreen` shows `SelectionBar` for `Songs` or `Folders`.

**Steps**
1. Add the selection treatment to `FolderRow`.
2. Wire `FoldersTab` and `FolderScreen`; pass the selection state/actions from
   `LibraryScreen` and the NavHost.
3. Keep the existing `onOpen` behaviour when no selection is active.
4. Add `BulkEditTest` cases:
   - long-press a top-level folder selects every track in it and its
     subfolders (assert the count and the bulk-edited album on both a direct
     and a nested track);
   - tapping the folder again clears the subtree;
   - tapping the folder while selection is active toggles without navigating.
5. Add a `DetailPagesTest` case for a subfolder row inside a folder page.
6. Ensure the selection bar appears on the Folders tab and the header shows
   the selected count.

**Verification**
- `./gradlew :app:testDebugUnitTest` → passes.
- Instrumented `BulkEditTest`, `DetailPagesTest` → pass.
- Manual: Folders tab long-press → select all → bulk album change updates the
  nested tracks; Select all selects every root folder's tracks.

**Commit**
`feat(folders): add folder selection UI and counts`

## Phase 6 — Branding

### Task 6.1 — Shrink the launcher foreground and use the app mark on Home

**Files**
- `app/src/main/res/drawable/ic_launcher_foreground.xml`
- `app/src/main/res/drawable/ic_launcher_monochrome.xml`
- `app/src/main/java/dev/benyamin/lethe/ui/library/LibraryScreen.kt`
- `app/src/main/res/values/strings.xml` (only if the "L" had a content description)

**Interfaces**
- Both adaptive layers change the group to:
  ```xml
  android:scaleX="0.05405408"
  android:scaleY="0.05405408"
  android:translateX="20.16214"
  android:translateY="20.89188"
  ```
  The path data and viewport stay unchanged.
- `ic_splash_glyph.xml` is not touched.
- `LibraryScreen`'s header replaces the 32 dp primary tile with the "L" text
  with `LetheMark(modifier = Modifier.size(32.dp))`.

**Steps**
1. Apply the scale and translation to both launcher layers.
2. Replace the header tile. Keep the title's start padding and weight.
3. Build and inspect the adaptive-icon preview. Confirm the monochrome layer
   uses the same transform so themed icons match.
4. Check that no `res/*.xml` file grows or uses an over-long `pathData`; run the
   release workflow's resource guard locally if it is cheap to do so.

**Verification**
- `./gradlew :app:assembleDebug` (via CI or an approved local build) → succeeds.
- Manual on the phone launcher: the foreground is visibly 20% smaller on both
  axes in normal and themed icon modes; the splash is unchanged; the Home
  header shows the blue `LetheMark` at 32 dp.

**Commit**
`feat(icon): shrink the launcher foreground and use the app mark`

## Phase 7 — Documentation and final verification

### Task 7.1 — Document favourites, schema 2 and the upgrade order

**Files**
- `docs/architecture.md`
- `docs/server.md`
- `docs/release.md`
- `README.md`

**Interfaces / content**
- `docs/architecture.md`: change "schema version 1" to "schema version 2"; note
  Room 5 and the favourite column in the library/sync paragraphs; mention that
  the queue is a top-level destination and the mini player appears on detail
  routes except the excluded set.
- `docs/server.md`'s "Upgrades and downgrades": add a server-first paragraph:
  deploy the schema-2 image before an app build that writes favourites; an old
  server ignores the field and a later pull can clear it; back up before the
  upgrade; an older server binary cannot open a schema-2 database. Add the app
  DB note: v0.1.3 cannot open a v5 database, so rolling back the app requires a
  build that understands v5 or clearing app data.
- `docs/release.md`: add a release-checklist item to capture fresh reference
  screenshots for Home, Now Playing, Queue and Favourites before publishing.
- `README.md`: add favourites to the library-views feature bullet and mention
  the full-screen queue as a bottom destination; do not change the screenshot
  table.

**Steps**
1. Apply the doc edits.
2. Check links and the changed commands/ports; no port changes are expected.
3. Confirm `docs/licenses.md` needs no change (no new dependency).

**Verification**
- `grep -R "schema version 1" docs README.md` returns nothing.
- `git diff --check` → no whitespace errors.
- Read the upgrade section and confirm it states server-first, backup-first,
  and no server downgrade without a restore.

**Commit**
`docs: document favourites, schema v2 and the server-first upgrade`

## Final verification gate

Run after Task 7.1. No commit; this is the handoff evidence.

**Server**
- `cargo fmt --check --manifest-path server/Cargo.toml` → clean.
- `cargo clippy --manifest-path server/Cargo.toml --all-targets -- -D warnings` → clean.
- `cargo test --manifest-path server/Cargo.toml` → all pass.
- `actionlint .github/workflows/release.yml .github/workflows/server-image.yml` → clean.
- Manual upgrade: start a schema-1 server from the previous image with a seeded
  database, take a backup, run the new image, run `doctor`, confirm schema 2 and
  that an existing track pulls with `favourite: false`. Restore the schema-1
  backup into a fresh volume and confirm it migrates on start.

**Android**
- GitHub Actions `CI` on the feature branch: `:app:testDebugUnitTest`,
  `:app:lintDebug` and the release workflow's `res/*.xml` guard are green.
- GitHub Actions `nightly.yml` (or an approved local emulator with
  `ANDROID_SERIAL=emulator-5554`):
  `:app:connectedDebugAndroidTest` is green. At minimum the affected classes
  are `MigrationTest`, `FavouritesUiTest`, `LibraryTabsTest`, `NavigationTest`,
  `SearchUiTest`, `PlaybackUiTest`, `QueueActionsTest`, `BulkEditTest`,
  `DetailPagesTest` and `AccessibilityTest`.
- `git diff --check` → clean.

**Manual acceptance**
- Now Playing Light/Dark/OLED: no dead block; seek at 0/50/100% has no ring;
  repeat cycles three icons with a constant "Repeat" label; Share is gone.
- Search: header icon opens it, back arrow returns, first open focuses, return
  from a result keeps the keyboard closed.
- Mini player: appears on album/artist/genre/folder/playlist/settings/search,
  not on Now Playing/Queue/Tag editor/Onboarding; close stops audio, empties
  the queue and removes the notification.
- Queue: bottom nav selected, standard heading, no back arrow, overflow works.
- Favourites: heart on Now Playing and rows, hidden in selection; tab order and
  empty copy; Home panel appears only after the first favourite; Play/Shuffle
  and See all work.
- Sync: two devices exchange a favourite; the conflict inbox shows the field
  with Yes/No; app-data export/restore keeps it.
- Folders: long-press and tap toggle the subtree; recursive counts match;
  selection bar and bulk edit work on the Folders tab.
- Icon: launcher foreground 20% smaller; splash unchanged; Home mark is the
  blue `LetheMark`.

## Dependencies / ordering

- Task 1.1 must land before any favourite UI (2.x).
- Task 1.2 must land and be deployed before Task 1.3 is used against a live
  server. Task 1.3's app code can compile without the server, but a sync test
  against an old server would lose the flag.
- Task 2.1 must land before 2.2 and 2.3; it supplies the row action and the
  Now Playing heart.
- Task 3.2 must land before 3.3, because 3.3 removes Search from the bottom bar;
  the header entry keeps Search reachable in the interval.
- Task 3.1's scaffold visibility is independent of 3.3 but must handle the
  `queue` route from the start (it does).
- Task 4.1, 4.2 and 4.3 all touch Now Playing; land them in order to avoid
  conflicts. Task 4.1 follows 2.1 because both edit the title block.
- Task 5.1 must land before 5.2.
- Task 6.1 is independent.
- Task 7.1 follows all code and schema changes.

## Risks + rollback

- **Server-first skew.** Deploying the app first can lose favourites on the
  next pull. Roll back the app, upgrade the server, then re-apply favourites.
  There is no version handshake; the docs are the guard.
- **Schema rollback.** Server schema 2 is forward-only. Rolling back the server
  binary needs the pre-upgrade archive restored into a fresh volume. The app
  DB is also forward-only for v0.1.3: rolling back requires a v5-aware build or
  clearing app data. Always export an app-data ZIP before upgrading.
- **Favourites conflict semantics.** The field is part of the whole-track
  last-writer-wins payload. A server edit to any field can conflict with a
  local favourite toggle; the inbox resolves it field by field. This is the
  intended reuse of the existing model, not a new merge engine.
- **Notification reprepare.** The predicate is deliberately narrow. If a future
  player state clears media items on stop, the notification will not return;
  the PlaybackController test pins the current contract.
- **SpacedColumn measurement.** Measuring children with unbounded height is safe
  for the fixed Now Playing sections but would be wrong for lazy content. Keep
  the component `internal` and document that it is only for fixed content in its
  KDoc.
- **Folder selection cost.** One prefix scan per tapped folder, off the main
  thread. Select all runs one scan per visible root, not per nested folder.
- **Icon scale.** The translation is computed from the path bounds, not the
  viewport; changing the path later requires recomputing both values. Note that
  in the drawable comment.

## Open questions

None. Every decision in the spec is `decided` or explicitly `assumed` (D57, D58).
