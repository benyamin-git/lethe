# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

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
