# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.5.0] - 2026-12-21

On-device YouTube downloads. Paste a public video, Shorts or playlist link,
pick tracks and download them through yt-dlp, FFmpegKit and TagLib into the
library without a Lethe server. The app now targets 64-bit ABIs only and ships
Room schema 6, server schema 3 and app-data archive version 3; back up before
upgrading because migrations are forward-only. Same signing key.

### Added

- Library top-bar Download entry opening a pinned "Download" page: fetch public
  YouTube videos, Shorts and playlists on-device, preview tracks with cover,
  title, channel, count, duration and skipped-unavailable note, and select
  tracks (in-library matches are disabled and marked "In library")
- Formats MP3 320 kbps, M4A AAC 256 kbps, Opus 160 kbps and Original
  (lossless remux/keep as M4A or Opus when possible); persisted options with
  MP3 320 + "Embed tags & cover art" default, snapshotted per queued track
- Persisted two-at-a-time foreground download queue with progress notification
  and Cancel all, automatic retry once for transient network failures, per-track
  progress, cancel and Retry, mapped errors and a 256 MB storage preflight pause
- Download naming `Downloads/<playlist>/<NN - Title>.<ext>` for playlists and
  `Downloads/<channel>/<Title>.<ext>` for single videos, with direct yt-dlp
  metadata, best YouTube thumbnail artwork, hash dedupe/linking and a synced
  nullable `youtubeId` / `youtube_id`
- Room schema 6 (`youtubeId`, download queue/history), server schema 3
  (`youtube_id` preserved when older payloads omit it) and archive version 3;
  restoring an archive clears device-local download history
- On-device engine stack: Chaquopy 17.2.0 with Python 3.13, pinned yt-dlp
  2026.12.12, yt-dlp-ejs 0.9.0 and dependency subset (no mutagen), vendored
  quickjs-ng 0.18.0, FFmpegKit Audio 8.1.7 and smart-exception 0.2.1
- Download page accessibility checks covering empty, error, expanded
  preview/options and active/failed/recent states

### Changed

- APK support is 64-bit only (`arm64-v8a`, `x86_64`); `armeabi-v7a` is dropped
- Builds require Python 3.13 for Chaquopy and CMake 3.22+ for the QuickJS-ng
  build; CI, release checks and docs record the engine stack and licenses
- Privacy wording states the app contacts YouTube only when fetching or
  downloading a link, with no account, cookies, analytics or crash reporting

### Fixed

- System/network WorkManager stops preserve the download queue so interrupted
  tracks resume instead of being discarded; explicit cancellation still clears
  active and queued items, and missed wake-ups are avoided
- Re-downloading a deleted track creates a live row instead of matching its
  tombstone; linked existing tracks enqueue sync; concurrent imports serialize
  dedupe; artwork is not left orphaned by duplicate imports
- Large playlist batches keep exact progress and Downloaded counts beyond the
  20 Recent entries; Active totals follow the current batch instead of an older
  failed one; disk-full conversion/write failures map to the storage reason
- Download options embed switch is a labelled switch row with 48 dp format
  segments and row actions; progress bars drop the stray stop-indicator dots

## [0.4.1] - 2026-12-19

The quiet-field backdrop pool now follows the selected accent, and the Light
and OLED pool alphas match the ClyTrade v0.13.7 calibration. Same signing key
and server schema; no uninstall or server upgrade is needed.

### Changed

- Glass backdrop pool tracks the active accent's theme primary (blue by
  default) in Light, Dark and OLED, updating live when the accent changes in
  Settings
- Light and OLED pool alphas now match ClyTrade v0.13.7 (Light .32/.15, Dark
  .141/.05, OLED .09/.032), replacing the stale Light .22/.10 and OLED
  .141/.05 values

## [0.4.0] - 2026-12-19

A live sync dashboard on the server page. Same signing key and server schema;
no uninstall or server upgrade is needed.

### Added

- Live backend activity on the server page: active uploads and mirror
  downloads with per-file track/cover metadata, progress bars, byte counters
  and failure counts, plus a Syncing status while mirror downloads run
- A Missing on this device section listing planned missing audio files and
  cover art with metadata, size, live download state and progress, low-space
  guidance, server-vs-device track counts and a Sync now pull hint for server
  tracks not yet in the local library
- A Conflicts section showing pending conflicts with type, title and summary,
  direct review links to each conflict and a Review all action, with the
  conflict count highlighted and server track/playlist counts on the status
  card

## [0.3.3] - 2026-12-18

A small album-screen cleanup. Same signing key and server schema; no uninstall
or server upgrade is needed.

### Removed

- The grey "Remove album from this device" button and its one-tap exclusion
  path; remove albums from a device through selection mode (Select all, then
  remove) with the existing confirmation

## [0.3.2] - 2026-12-17

A top-chrome edge fix. Same signing key and server schema; no uninstall or
server upgrade is needed.

### Changed

- Top chrome drops the bottom fade and returns to the flat frosted glass stack
  with its shared lift, no border under the last bar in glass-on, and the opaque
  hairline when glass is off

## [0.3.1] - 2026-12-16

A chrome, Now Playing and navigation pass. Same signing key and server schema;
no uninstall or server upgrade is needed.

### Added

- Now Playing is the centre bottom-bar destination with a standard top-level
  header and a new outline play-in-circle nav icon; bottom-bar taps use tab
  navigation and the mini player pushes Now Playing with normal back behavior
- The standard mini player now appears on Queue above the bottom navigation bar

### Changed

- Top chrome is pinned full-bleed behind the status bar on every shell screen,
  with page content scrolling and blurring beneath it; detail and secondary
  pages use one scrolling surface with lazy panel rows, and selection chrome
  pins above the selection bar
- Now Playing fits without scrolling at normal sizes: 16 dp padding and gaps,
  artwork shrinks to absorb leftover height with a 96 dp floor and scroll
  fallback below that floor; Repeat moves into the timeline/controls dock, Tags
  sits before the favourite heart, and the old bottom Repeat/Queue/Tags row and
  close button are removed
- Settings cards use a uniform 16 dp vertical gap and 4 dp section-heading
  padding
- Onboarding keeps its non-glass full-screen flow with local status-bar padding

### Removed

- Queue's custom now-playing card, Now Playing's bottom action bar and close
  action, and their unused strings and composables

## [0.3.0] - 2026-12-16

A full appearance pass and app-wide glass mode, with a system-font option. Same
signing key and server schema; no uninstall or server upgrade is needed.

### Added

- Settings → Appearance with live Light, Dark and OLED theme preview cards, six
  accent choices (Blue default, Teal, Green, Orange, Rose and Violet) that
  recolour primary, secondary and tertiary roles, App font (JetBrains Mono, the
  default) and System font specimen cards, and a Glass effects toggle
- App-wide glass mode, on by default: a quiet-field backdrop (centred cool pool,
  circular vignette and static grain), floating glass-chrome bars for headers,
  tabs and bottom navigation, blurred page cards, summary panels, docks, sheets,
  dialogs and menus, tint-only sub-cards, rows, fields and controls, and solid
  switches, theme previews and chart marks
- Accent choices persist in settings and are included in app-data backups

### Changed

- Light, Dark and OLED use the house pure-grey neutral palette; first run follows
  the system Light/Dark choice and OLED is opt-in
- Now Playing uses the same quiet-field backdrop as every other screen instead
  of artwork, and keeps its compact seek/transport dock with the In order/Shuffle
  selector below it and the Repeat/Queue/Tags row fixed at the bottom
- With Glass effects off, every surface returns to the opaque theme rungs,
  opaque chrome with per-bar hairlines, and opaque rung-3 menus

## [0.2.2] - 2026-12-12

The launcher and splash now use the in-app Old Persian la mark, with the
launcher sized and coloured to sit in parity beside Quill. Same signing key and
server schema; no uninstall or server upgrade is needed.

### Changed

- The launcher foreground and monochrome layers use the same la glyph as the
  in-app mark, scaled so the right bar matches Quill's launcher, on a
  pure-black tile
- The splash glyph uses the same la letter instead of the brush swirl

## [0.2.1] - 2026-12-11

Fixes the two issues found on the phone after v0.2.0. Same signing key and
server schema; no uninstall or server upgrade is needed.

### Fixed

- Toggling shuffle or in-order no longer interrupts the current track for a
  split second; the live queue is reordered in place instead of rebuilt
- The repeat-off slash now ends on the repeat loop instead of crossing outside
  its main foreground

## [0.2.0] - 2026-12-11

Favourites, a full Queue destination, and a pass over Now Playing, search,
folders, the mini player and the launcher icon. The first release signed with
the permanent key.

### Added

- Favourite songs: a heart on Now Playing, on every song row and in the queue,
  a Favourites tab after Songs, and a Home panel once a song is favourited
- Favourites sync between devices, resolve through the conflict inbox, and are
  included in app-data exports; server schema v2 carries the flag
- Queue is a bottom destination with its own header and no back arrow
- Search opens from a Library header icon, with a back arrow and focus on the
  first open
- Folder rows select their whole subtree while a selection is active, with
  recursive track counts

### Changed

- Now Playing fills the screen: section gaps grow up to 32 dp, the content is
  centred, and the screen scrolls on short viewports or large font scales
- The seek thumb has no ring, repeat shows three distinct icons with a constant
  "Repeat" label, and Share is gone
- The mini player is visible on detail pages; its close button stops playback,
  clears the queue, hides the card and dismisses the notification
- The launcher foreground and monochrome layers are 20% smaller, and Home uses
  the Lethe mark instead of the "L" tile
- Room is version 5, with an automatic migration from version 4

### Fixed

- A dismissed playback notification reappears with the queue, track and
  position preserved, paused, and the mini player resumes from that state
- Favourite hearts update live on Now Playing and in the queue after a sync or
  conflict resolution
- The documented `docker run … restore` command works again: restore staging
  happens inside the data directory, so it no longer needs a writable parent or
  a same-filesystem mount

### Upgrade notes

- v0.2.0 is signed with the new permanent key (`CN=Lethe Releases`). Installing
  it over a v0.1.x build requires uninstalling first, which removes the
  app-managed library and database unless they were exported or synced.
- Deploy the schema-2 server image before running an app build that writes
  favourites; see [docs/server.md](docs/server.md#upgrades-and-downgrades).

## [0.1.3] - 2026-12-08

### Changed

- New launcher icon, themed monochrome layer and splash glyph: the brush-inked
  Lethe swirl in white on the dark ground

### Fixed

- A background sync no longer resets the progress of a pass that is already
  running; a user-started sync keeps its notification and counters

## [0.1.2] - 2026-12-08

Fixes the issues found on the phone after v0.1.1.

### Added

- Settings → Permissions with notification, Android 17 local-network and
  battery-optimization rows, the current status and an action per row
- Live sync progress on Home and in Sync settings (phase, files, bytes and
  the last result), persisted across app restarts
- Long syncs started from the app or an import run as a foreground job, so
  closing the screen no longer cancels a first upload

### Fixed

- Now Playing fits a phone screen again: the artwork shrinks to leave room
  for the title, seek bar and transport controls
- Dragging the Now Playing timeline moves the thumb and seeks to the chosen
  position instead of snapping back
- Reordering the queue while shuffle is on no longer restarts the current
  track; the queue shows and edits the shuffle order
- Removing a queue item keeps the shuffle order instead of resetting it
- The static "Offline" chip is gone from the library header
- The sync chip says Synced only after a successful pass with no pending
  changes; a reachable server alone shows Online

## [0.1.1] - 2026-12-08

Patch release for Android 17.

### Fixed

- Sync setup on Android 17: Lethe now declares and requests the new local
  network permission before testing, saving or syncing a server, so a server
  on the same Wi-Fi is reachable again

### Changed

- The server is unchanged; the v0.1.1 image is the same code as v0.1.0

## [0.1.0] - 2026-12-08

First public release.

### Added

- Offline-first Android player for MP3, FLAC, M4A, OGG/Opus and WAV, with a
  fully app-managed library that plays without a network
- SAF folder import, duplicate detection, manual rescan, missing-file
  recovery and library export with current tags written
- Home, Songs, Albums, Artists, Genres, Playlists, Folders and grouped instant
  search
- Single-track and bulk metadata editing, plus explicit "Write tags to file"
  through TagLib for every supported format
- Playlists with cover mosaics, a full-screen reorderable queue, shuffle and
  repeat, queue restoration and "save queue as playlist"
- User-owned listening analytics, a year/all-time dashboard and a five-page
  shareable Year in Review
- Optional self-hosted sync of metadata, playlists, listening history and full
  audio files, with ordered server URLs, conflict review and per-device tokens
- Full-mirror downloads with storage preflight, per-track/album exclusions,
  resumable transfers, SHA-256 verification and re-download of missing files
- App-data backup and restore as a plain ZIP, plus raw play-history and daily
  aggregate exports
- Rust Axum server with SQLite, token management, quotas, trash/GC, validated
  backups, automatic migrations and a multi-arch Docker image
- Quiet Current design in Light, Dark and OLED, the Old Persian *la* launcher
  mark, the accessibility floor and an About screen with license notices
- Minified universal APK signed with a temporary test key, and a tag-driven
  release workflow

### Known limitations

- Gapless playback is best-effort; sample-accurate gapless is not guaranteed
- Phones only: no tablet two-pane layout, Android Auto, widgets, Wear OS or TV
- No custom TLS certificate import or pinning; use a system-trusted certificate
  (for example Tailscale) or confirm plain HTTP on a trusted LAN
- No streaming playback, lyrics, equalizer, sleep timer or smart playlists
- The UI is English-only in this release
- Release signing uses a temporary test key. A permanent key is planned for a
  future version; replacing it requires uninstalling this build once
