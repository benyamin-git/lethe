# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project uses
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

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
