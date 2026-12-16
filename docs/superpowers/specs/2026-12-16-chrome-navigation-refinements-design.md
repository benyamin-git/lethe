# Chrome, Now Playing and Navigation Refinements — Design Spec

**Status:** Final
**Date:** 2026-12-16
**Mockup direction:** No new mockup pass. Existing Quiet Current / glass decisions in
[`docs/mockups/decisions.md`](../../mockups/decisions.md) remain the style baseline;
this spec records an addendum there for the layout changes. The top-bar reference is
`clytrade` `v0.12.0` (read-only inspection; its working tree was not touched).

## Objective / why

v0.3.0 shipped app-wide glass, but several edges still read wrong on device: the top
chrome sits below the status bar and stays in flow on detail/secondary screens, so it
does not look like a floating layer over the page; Now Playing still needs to scroll on
normal phones even though it is the primary playback surface; the Settings appearance
cards touch each other; Queue uses a bespoke current-track card instead of the mini
player every other screen uses; and Now Playing is not a bottom-bar destination, forcing
a fixed Repeat/Queue/Tags action bar instead of the main navigation. This batch fixes
those in one coherent pass: full-bleed pinned chrome on every shell screen, Now Playing
as the centre bottom-bar tab with a scroll-free fit layout and its controls moved into
the content, Queue showing the standard mini player, uniform Settings card spacing, and
an updated accessible documentation record.

## Success criteria / definition of done

1. A shared `ChromeScreen` wrapper pins a `GlassChromeStack` at the top of the screen,
   spans its background behind the status bar (via consumption-aware
   `statusBarsPadding` inside the bar content), and exposes the measured top inset to
   the screen's scrolling content; `LetheScaffold` no longer applies
   `statusBarsPadding` to route content. Onboarding keeps its own status-bar padding and
   its non-glass flow.
2. On every shell screen (Library, Queue, Now Playing, Stats, Settings, detail pages,
   Playlist, Search, Tag Editor, Year Review, Sync Setup, Conflicts, Settings subpages),
   scrolling content passes under the pinned top chrome and is blurred by Haze in
   glass-on mode. The chrome stack paints one shared lift and only stacked bars show a
   divider; glass-off mode uses the same full-bleed pinned geometry with opaque
   `surface2` chrome and its bottom hairline.
3. Detail and secondary pages scroll as one page under the pinned chrome: detail
   headers split into a pinned `DetailChromeBar` and a scrollable `DetailHeaderContent`;
   `SelectionHeaderContent` becomes pinned selection chrome replacing the normal bar
   while selecting, with `SelectionBar` remaining the bottom action bar; existing header
   variants and accents (topLabel vs back-arrow bar, Playlist reorder Done/overflow,
   Search back arrow, Tag editor header, Sync header chip, Year Review `primaryLine`
   divider) are preserved.
4. Detail track lists (Album, Artist, Genre, Folder, Playlist) use a single
   `LazyColumn` per page: header items scroll under chrome and track/folder rows stay
   lazy while keeping the rounded glass panel look via a reusable panel-row treatment
   (first/last rounded, no per-row shadow).
5. Bottom destinations, left to right, are Library, Queue, Now Playing, Stats, Settings.
   Now Playing uses label "Now Playing" and the new 24 dp 1.8 dp-stroke outline
   `ic_nav_now_playing` (circle outline with centred play triangle).
6. Now Playing is a top-level page with a standard left-aligned "Now Playing"
   `headlineMedium` heading (heading semantics) and no down-arrow close button. Bottom
   bar tab taps use standard tab navigation; tapping the mini player pushes Now Playing
   with `launchSingleTop` so system back returns to the originating screen.
7. Now Playing fits without scrolling at normal phone sizes: fixed 16 dp horizontal and
   vertical padding, fixed 16 dp gaps between artwork, title row, timeline/controls dock
   and playback mode. Artwork is square and sized from the remaining height/width; a
   96 dp artwork floor is kept, and vertical scrolling is used only when that floor
   would overflow the viewport. When nothing is playing, the pinned header and
   "Nothing is playing" empty state show above the bottom nav with no dock/artwork/mode
   controls.
8. Repeat lives inside the glass timeline/controls dock: a 48 dp leading spacer, the
   centred Previous / Play-Pause / Next transport group, and a 48 dp Repeat icon button
   on the right. Repeat is icon-only with three state icons, `textSecondary` tint when
   off and `onSurface` when on, content description "Repeat", state description
   Repeat off/all/one, and `testTag("now-playing-repeat")`. The PLAYBACK MODE label and
   In order/Shuffle two-segment control stay below the dock unchanged.
9. Tags is an icon-only 48 dp `ic_tag` button placed before the favourite heart in the
   Now Playing title row (`testTag("now-playing-tags")`, content description "Tags");
   the heart remains the right-most trailing action. The bottom Repeat/Queue/Tags bar
   and all Now Playing close/queue actions are removed.
10. Queue deletes `CurrentTrackPanel`; the standard mini player shows docked above the
    bottom nav on Queue. Mini player visibility is every route except Now Playing, Tag
    editor, Onboarding, selection mode, and when no track is playing.
11. Settings uses a uniform 16 dp vertical gap between top-level `LazyColumn` items;
    `SettingsSection` takes a `titleTopPadding` parameter (default 20 dp) and the main
    Settings screen passes 4 dp so headings sit 20 dp below the previous card without
    affecting About/Sync setup spacing.
12. Dead code and strings are removed: `CurrentTrackPanel`,
    `SecondaryPlaybackActions`/`SecondaryAction`, the Now Playing bottom bar/close
    callback, `NowPlayingActions.openQueue`, `NowPlayingScreen`'s `onClose`,
    `now_playing_close`, `now_playing_queue`, `queue_now_playing`, `queue_playing`,
    `queue_paused`, and the temporary old `DetailHeader`/`SelectionHeader` wrappers once
    migrated. `now_playing_label` reads "Now Playing"; `nav_now_playing` is added.
13. Tests are updated and extended: `NavigationTest` (five destinations in order, Now
    Playing tab, Queue mini player, detail-page snapshot), `PlaybackUiTest` (Repeat in
    dock, Tags before heart, no Now Playing queue action, no scroll at normal size,
    scroll fallback at extreme size), a JVM unit test for the artwork-size calculation,
    and all Now Playing constructor call sites in `FavouritesUiTest`, `ArtworkUiTest`,
    `QueueActionsTest` and `AccessibilityTest` compile and pass. No user-visible English
    is hard-coded in composables.
14. Docs are updated: `AGENTS.md` Design, `docs/architecture.md`, `README.md`,
    `docs/accessibility.md` (TalkBack order, dynamic-type note, manual pass marked for
    re-verification), plus a dated addendum in `docs/mockups/decisions.md`. Historical
    `docs/releases/v0.3.0.md` and `docs/screenshots/` are untouched.
15. Verification is green: `bash scripts/ci-android.sh` via GitHub Actions (public repo)
    and the affected instrumented tests via `nightly.yml` or an approved local emulator
    pinned with `ANDROID_SERIAL=emulator-5554`, plus a manual on-device visual pass.
    No version bump, signing, release, database/schema, server, sync or dependency
    changes are made.

## Scope

### In scope

- Shared `ChromeScreen` pinned full-bleed chrome wrapper, offset calculation and Haze
  content-source ownership.
- Conversion of every shell screen to pinned chrome / whole-page scrolling under it,
  including selection-mode chrome and the `DetailHeader` split.
- Panel row treatment for lazy detail track lists.
- Bottom navigation with Now Playing as the centre tab, new nav vector icon, label
  strings, tab/mini-player navigation behavior.
- Now Playing header, fit layout, dock Repeat control, Tags button, empty state, removal
  of the bottom action bar/close/queue action and associated dead code/strings.
- Queue current-track card removal and mini player visibility rule.
- Settings spacing and `SettingsSection` heading padding parameter.
- Tests (unit + instrumented), docs and mockup addendum.

### Non-goals (explicitly out)

- New mockups, regenerating `docs/screenshots/`, or re-capturing release shots.
- Onboarding redesign (it stays non-glass and full-screen, keeping status-bar padding
  locally so its visuals do not change).
- Any Room schema/migration, server, sync, backup or playback-engine behavior change.
- Any change to Now Playing's seek bar geometry, favourite behavior, playback-mode
  semantics, or Repeat mode cycle logic.
- Changing About/Sync setup/Settings-subpage card spacing beyond what the shared
  `DetailHeader`/`ChromeScreen` migration requires.
- New dependencies, analytics/telemetry, or privacy-log changes.
- Version bump, signing, tagging, GitHub release or server image publication.

## Decision log

| # | Decision | Rationale | Status | Source |
| --- | --- | --- | --- | --- |
| D1 | Plan directly without a new mockup pass, using Quiet Current + glass direction and `clytrade` v0.12.0 read-only as the visual reference. | Existing approved direction plus concrete reference covers the style; faster than a new mockup cycle. | decided | user |
| D2 | Write and commit the spec and plan under `docs/superpowers/` (spec first, then plan). | Planning records live with earlier specs/plans. | decided | user |
| D3 | Keep this as one UI refinement plan rather than splitting per screen. | Changes share shell navigation and chrome seams. | assumed | recommendation |
| D4 | Adopt the full `clytrade` v0.12.0 float: top chrome spans behind the status bar and overlays scrolling content on every shell screen (Onboarding excepted); one shared glass-chrome stack material, one shared lift, divider only between stacked bars. | Current bar reads as a slab below the status bar and stays in flow on detail pages. | decided | user |
| D5 | Structure pinned chrome through a shared `ChromeScreen` wrapper that measures its chrome stack height and exposes `topInset`; `LetheScaffold` stops applying `statusBarsPadding`; screens keep owning bar content. | Avoids duplicated inset logic across all screens and supports incremental migration. | decided | user |
| D6 | Glass-off mode keeps the same full-bleed pinned geometry with opaque `surface2` chrome and its bottom hairline. | One layout regardless of Glass effects; only material changes. | decided | user |
| D7 | Convert all detail/secondary pages to whole-page scrolling under the pinned chrome (detail list pages, Playlist, Conflicts, Settings subpages, Search, Tag Editor, Year Review, Sync Setup). | Content must pass under and blur beneath chrome everywhere. | decided | user |
| D8 | Detail track lists use one `LazyColumn` per page with header items and lazy panel-styled rows (rounded first/last, no per-row shadow) rather than nested scroll containers or non-lazy columns. | Preserves lazy performance for huge folders while matching full-page scroll. | decided | user |
| D9 | `SelectionHeaderContent` becomes pinned status-bar-spanning glass chrome replacing normal chrome on detail pages and Library tabs while selecting; `SelectionBar` stays the bottom action bar. | Keeps selection mode consistent with the new chrome. | decided | user |
| D10 | Keep existing header visuals and variants: back-arrow-only vs centred topLabel bar, Playlist reorder Done/overflow actions, Search back arrow, Tag editor header, Sync header chip, Year Review `primaryLine` divider. | Avoid unrelated visual redesign; only placement changes. | decided | user |
| D11 | Leave Onboarding unchanged as a full-screen non-glass flow; it retains status-bar padding locally after the shell stops applying it. | Onboarding is pre-shell and not part of the glass shell. | decided | user |
| D12 | Bottom destinations become Library · Queue · Now Playing · Stats · Settings (Now Playing centre). | User selected the five-tab layout with Now Playing centre. | decided | user |
| D13 | Now Playing tab label is "Now Playing"; new 24 dp outline `ic_nav_now_playing` is a 1.8 dp stroked circle with a centred play triangle outline. | Matches the nav icon family and names the page. | decided | user |
| D14 | Now Playing header becomes the standard left-aligned "Now Playing" `headlineMedium` heading with heading semantics; down-arrow close button removed. | Now Playing is a bottom-bar page, not a pushed child with a close affordance. | decided | user |
| D15 | Now Playing removes the need to scroll at normal sizes with fixed 16 dp horizontal/vertical padding and 16 dp gaps; artwork square size = min(available width, leftover height), 96 dp floor; vertical scroll kept only as fallback when 96 dp floor would overflow; empty state keeps pinned header + centred "Nothing is playing" + bottom nav. | User wants fit without scroll; the 96 dp floor + fallback protects very large font scales/short viewports. | decided | user |
| D16 | Keep title `maxLines = 2` and byline `maxLines = 1` unchanged. | Existing truncation behavior; no reason to change. | assumed | recommendation |
| D17 | Repeat moves into the timeline/controls glass dock as a 48 dp icon button on the right with a 48 dp leading spacer keeping transport centred; icon-only, three state icons, `textSecondary` off / `onSurface` on, content description "Repeat", state description Repeat off/all/one, `testTag("now-playing-repeat")`. | User chose dock placement on the right of transport. | decided | user |
| D18 | Keep the PLAYBACK MODE label and the In order / Shuffle two-segment glass track below the dock unchanged. | Only Repeat was requested to move. | decided | user |
| D19 | Tags becomes an icon-only 48 dp `ic_tag` button before the favourite heart in the title row (`testTag("now-playing-tags")`, content description "Tags"), heart remains right-most. | User chose icon-only before the heart so the heart stays trailing like other rows. | decided | user |
| D20 | Queue deletes `CurrentTrackPanel` and shows the standard mini player docked above the bottom nav; mini player shows everywhere except Now Playing, Tag editor, Onboarding, selection mode, and no-track. | Replaces a bespoke card with the standard now-playing surface used elsewhere. | decided | user |
| D21 | Bottom-bar tab navigation uses the standard tab pattern (`popUpTo` start destination, `saveState`, `launchSingleTop`, `restoreState`); mini-player tap pushes `now-playing` with `launchSingleTop` so back returns to the originating screen. | Tabs should not stack; detail pages should remain reachable via back from the mini player. | decided | user |
| D22 | Settings uses uniform 16 dp vertical spacing between top-level items; `SettingsSection` gains `titleTopPadding: Dp = 20.dp` and Settings passes 4 dp, keeping About/Sync setup defaults. | Fixes touching appearance cards and normalizes heading rhythm without changing other screens. | decided | user |
| D23 | Remove dead code and strings: `CurrentTrackPanel`, `SecondaryPlaybackActions`, `SecondaryAction`, Now Playing bottom bar/close, `NowPlayingActions.openQueue`, `NowPlayingScreen` `onClose`, old `DetailHeader`/`SelectionHeader` wrappers after migration; remove `now_playing_close`, `now_playing_queue`, `queue_now_playing`, `queue_playing`, `queue_paused`; set `now_playing_label` to "Now Playing" and add `nav_now_playing` = "Now Playing". | Keeps code and string resources honest after the moves. | decided | user |
| D24 | Update affected tests and add targeted coverage for the five-tab bar, Queue mini player, no-scroll Now Playing at normal size, scroll fallback at extreme size, dock Repeat states, Tags opens editor, and an artwork-size unit test. | Prevents regressions in the new layout/navigation contract. | decided | user |
| D25 | Docs updated: `AGENTS.md` Design, `docs/architecture.md`, `README.md`, `docs/accessibility.md` (TalkBack order, dynamic-type note, manual pass marked pending re-verification) and a dated addendum in `docs/mockups/decisions.md`; repo release notes and `docs/screenshots/` untouched. | Keeps docs truthful without claiming a new manual TalkBack pass or new screenshots. | decided | user |
| D26 | Verification gate: `bash scripts/ci-android.sh` via GitHub Actions, affected instrumented tests via `nightly.yml` or an approved local emulator pinned with `ANDROID_SERIAL=emulator-5554`, and a manual visual pass. | Matches repo offload policy and validates visual changes. | decided | user |
| D27 | Stop at implementation + docs; no version bump, signing, release, Room/server/sync change, or new dependencies. | Release work is separate; no data model changes are needed. | decided | user |
| D28 | `ChromeScreen` measures its chrome stack height after composing the status-bar padding inside the bar, so screens convert correctly while `LetheScaffold` still pads and become full-bleed when the shell padding is removed. | Compose insets consumption keeps intermediate commits visually correct and avoids double top padding. | assumed | recommendation |
| D29 | Panel-row styling reuses `glassSub` tokens (panelSub fill, sheen, hairline border, lit top edge) with first/last rounded shapes and no per-row shadow. | Keeps detail lists close to `ListPanel` visually without shadow banding between lazy rows. | assumed | recommendation |
| D30 | On Songs, Favourites and Playlists tabs, convert to a single `LazyColumn` with the leading row (count/sort/filter, Play/Shuffle, section header + New) as the first scroll item and track/playlist rows using panel-row styling, so the whole tab scrolls under the pinned chrome; the card wraps its rows instead of filling the remaining height. | Keeps whole-page scroll under chrome consistent across tabs without pinning extra chrome height. | decided | user |

## Architecture

### 1. Shell and `ChromeScreen`

`ui/components/ChromeScreen.kt` adds:

```kotlin
@Composable
fun ChromeScreen(
    chrome: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (topInset: Dp) -> Unit,
)
```

`ChromeScreen` fills its parent with `screenBackground()`. It measures the chrome slot
first (a `GlassChromeStack` wrapping `Box(Modifier.statusBarsPadding()) { chrome() }`,
aligned TopCenter, full width) and passes the resulting stack height as `topInset` to
`content`, which is drawn behind the chrome in a full-size `Box` carrying
`hazeContentSource()`. Screens apply `topInset` as top padding/content padding inside
their own scroll containers so content starts below the chrome at rest and scrolls
under it. Because `statusBarsPadding()` is inset-consumption-aware, converting screens
before removing `LetheScaffold`'s `statusBarsPadding()` produces no double padding; the
final shell task removes that scaffold padding and adds it to `OnboardingScreen`, at
which point every converted chrome spans behind the status bar automatically.

`GlassChromeStack` keeps its current glass-on haze + tint + sheen + shared lift and
glass-off opaque `surface2` + bottom hairline behavior; only its placement and status
bar coverage change through `ChromeScreen`.

### 2. Detail and secondary headers

`DetailHeader.kt` splits into:

- `DetailChromeBar(onBack, modifier, topLabel = null, actions = {})` — pinned bar
  content only (no `GlassChromeStack`), preserving both existing variants.
- `DetailHeaderContent(title, modifier, subtitle, meta, footnote, artworkHash,
  artworkShape, artworkArtist, showArtwork, artwork)` — the title/artwork block meant
  to be the first scroll item.

`SelectionBar.kt` splits `SelectionHeader` into `SelectionHeaderContent(count, onClose,
onSelectAll, modifier)` (bar content only) while `SelectionBar` stays as the bottom
chrome action bar. Detail pages wrap their whole content in `ChromeScreen` with a
conditional chrome slot (selection header vs detail bar). `SelectionBar` overlays the
bottom of the detail screen while selecting and scroll content adds bottom clearance.

Library selection chrome: `SongsTab`, `FavouritesTab` and `FoldersTab` wrap their
scrollable content in a `ChromeScreen` whose chrome slot is `SelectionHeaderContent`
when `selection.active`; while not selecting they use the `topInset` supplied by
`LibraryScreen` through `LocalLibraryChromeInset`.

Library tabs: tabs whose content already fills behind the chrome keep their scroll
container and apply the inset through content padding. Songs, Favourites and Playlists
(move leading row into the `LazyColumn`) convert to a single `LazyColumn` whose leading
row (count/sort/filter, Play/Shuffle, or section header + New) is the first scroll item
and whose rows use `panelRow` styling; the card wraps its rows instead of filling the
remaining height. Home, Albums, Artists, Genres and Folders keep their existing scroll
structure with the content inset moved into the scroll container where needed.

All header-based screens convert: Album, Artist, Genre, Folder, Playlist, Conflicts
inbox/detail, About, Data, LibraryData, StatsData, Storage, Exclusions, NetworkSettings.
Search becomes a single `LazyColumn` (field + loading + recent/results items) with
pinned back/title chrome; Tag Editor pins its header while fields scroll beneath it and
keeps its bottom actions bar; Year Review pins its header plus `primaryLine` divider and
gives pager pages the top inset; Sync Setup pins its title/chip header over its
`LazyColumn`.

### 3. Lazy panel rows

`ListPanel.kt` (or a new `PanelRows.kt`) gains a reusable row surface:

```kotlin
enum class PanelRowPosition { Single, First, Middle, Last }

@Composable
fun Modifier.panelRow(position: PanelRowPosition): Modifier
```

It paints the `glassSub` tier without per-row shadow: first row rounds top corners and
draws the lit top edge, last row rounds bottom corners, single rounds all corners, middle
rows keep straight sides; existing internal dividers separate rows. Album/Artist/Genre/
Folder track lists and Folder subfolders, plus Playlist rows (normal and reorder rows),
use a single `LazyColumn` with `DetailHeaderContent` / `PlayShuffleRow` / section header
items and `panelRow` track items. `ListPanel` remains for non-scrolling grouped content.

### 4. Navigation and Now Playing

`topLevelDestinations` becomes `Library, Queue, NowPlaying, Stats, Settings`.
`BottomNav` adds label (`nav_now_playing` = "Now Playing") and icon
(`ic_nav_now_playing`: 24 dp viewport, 1.8 dp stroked circle with a centred play
triangle outline) branches for `Destination.NowPlaying`. `routesWithoutMiniPlayer`
becomes `{NowPlaying, TAG_EDITOR_ROUTE, Onboarding}`; Queue shows the standard mini
player above the nav when a track exists. Mini-player open keeps pushing `now-playing`
with `launchSingleTop`; bottom-nav taps keep the existing tab pattern.

`NowPlayingScreen` is wrapped in `ChromeScreen` whose chrome slot is a left-aligned
`headlineMedium` "Now Playing" heading (semantics heading, 16 dp horizontal padding,
min 48 dp height). The `onClose` parameter and bottom action chrome are deleted;
`NowPlayingActions.openQueue` is deleted and `LetheNavHost` stops wiring both.

Content uses `BoxWithConstraints` to compute the available fit height:

- horizontal/vertical padding: 16 dp; gap: 16 dp;
- fixed children: title row (title + byline + tags + heart), timeline/controls dock,
  `PlaybackModeSelector`;
- artwork size = `min(maxWidth - 32.dp, max(96.dp, viewportHeight - fixedHeight -
  16.dp * 3))`; a custom fit column measures the fixed children and sizes/places the
  square artwork first, reporting `max(viewportHeight, naturalHeight)`;
- the existing `verticalScroll` remains as the fallback so when the 96 dp floor plus
  fixed content exceeds the viewport the page scrolls to keep controls reachable;
- when the track is null, render only the centred "Nothing is playing" state below the
  pinned header.

Title row order: title/byline column, Tags icon button (`ic_tag`, 48 dp, content
description `now_playing_tags`, tag `now-playing-tags`), heart button (unchanged tag
`now-playing-favourite`). Dock: existing `SeekBar` + times then a Row with 48 dp spacer,
`TransportControls(Modifier.weight(1f))`, and a 48 dp Repeat icon button with
three-state icon, tint, content description `now_playing_repeat`, state description from
the existing repeat strings, and tag `now-playing-repeat`. `PlaybackModeSelector` stays
as-is. A small internal `artworkSizePx(...)` helper backs the fit layout and a JVM unit
test.

### 5. Queue and Settings

`QueueScreen` deletes `CurrentTrackPanel` and its strings; it keeps its title/overflow
chrome and queue list, converted to pinned chrome in the migration phase. The mini
player appears through the shell bottom bar as on other top-level pages.

`SettingsScreen` adds `verticalArrangement = Arrangement.spacedBy(16.dp)` to its
`LazyColumn`; `SettingsSection` gains `titleTopPadding: Dp = 20.dp` applied to its
heading text, and the main Settings screen (including `PermissionsSection`) passes
`4.dp`. About/Sync setup keep the default 20 dp.

### 6. Resources and docs

`strings.xml`: update `now_playing_label` to "Now Playing", add `nav_now_playing` "Now
Playing", delete `now_playing_close`, `now_playing_queue`, `queue_now_playing`,
`queue_playing`, `queue_paused`. New `res/drawable/ic_nav_now_playing.xml`.

Docs: update `AGENTS.md` Design, `docs/architecture.md` App/playback section,
`README.md` feature bullet, `docs/accessibility.md` Now Playing/Queue TalkBack order
and dynamic-type note (marking the manual TalkBack pass as needing re-verification for
the changed screens), and append a dated addendum to `docs/mockups/decisions.md`
recording that the 2026-12-16 shots predate the floating top bar, Now Playing tab and
controls, Queue mini player and Settings spacing.

## Risks + rollback

| Risk | Mitigation / rollback |
| --- | --- |
| `ChromeScreen` measurement or Haze source layering regresses blur on some screens. | Keep ChromeScreen's content layer as the single `hazeContentSource()` and verify glass on/off visually in Light/Dark/OLED; fall back to keeping the screen's scroller as haze source if SubcomposeLayout ordering misbehaves. |
| Detail-page whole-page scroll changes reachability/performance on huge folders. | Lazy panel rows keep rows lazy; selection bar gets bottom clearance; verify Album/Playlist/Folder with long lists. |
| Now Playing floor fallback still overflows or hides controls at huge font scales. | Keep verticalScroll fallback; verify at 200% font scale and a short 360×420 viewport that controls are scroll-reachable and at normal sizes scroll range is 0. |
| Incremental chrome migration breaks status-bar inset before the shell flip. | `ChromeScreen` measures the actual chrome stack height including consumption-aware `statusBarsPadding`; keep the shell padding until every screen is converted, then remove it with onboarding padding in the same commit. |
| Selection chrome is lost/double-rendered on Library tabs during migration. | Drive selection chrome from the same `selection.active` condition in LibraryScreen/tabs; verify selection mode in Songs, Favourites, Folders and detail pages. |
| Back stack regression from promoting Now Playing to a tab. | Bottom-bar taps use the tab pattern; mini-player tap keeps push (`launchSingleTop`); cover both in NavigationTest. |
| Removing old strings breaks references. | Search for each key before deletion; CI compile catches stale references. |

Rollback: revert the feature commits; no data, schema, server or sync state changes, so
rolling back needs no migration or cleanup.

## Dependencies / ordering

1. `ChromeScreen` and split chrome/panel primitives first (Phase 1); then feature
   changes can consume `ChromeScreen` without throwaway layout code.
2. Navigation bottom-bar/Queue mini-player visibility, then Now Playing rework, then
   Queue card removal, then Settings spacing (Phase 2).
3. Convert top-level screens, then detail pages, then secondary/settings screens, then
   Search/Tag Editor/Year Review/Sync Setup; flip the shell's status-bar padding and
   add onboarding padding only after every screen is converted (Phase 3).
4. Tests travel with their feature/migration tasks; docs and mockup addendum last
   (Phase 4), followed by the verification gate.

## Open questions

None. Every decision is `decided` or explicitly flagged `assumed` (D3, D16, D28, D29).
