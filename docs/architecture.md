# Architecture

Lethe is one repository with two deliverables: an Android app that owns a full
local music library, and an optional Rust server that keeps several devices in
sync. The authoritative requirements and decision log are in the
[design spec](superpowers/specs/2026-12-05-lethe-design.md); the implementation
order is in the [plan](superpowers/plans/2026-12-05-lethe.md).

## Shape

```text
┌──────────────────────────── Android app ────────────────────────────┐
│ Compose UI + ViewModels                                             │
│        │                                                            │
│ Library, tags, playlists, stats, backup      Playback (Media3)      │
│        └──────────────┬──────────────────────────────┬──────────────┘
│                    Room 3                          ExoPlayer        │
│                       │                                             │
│              app-managed music files                               │
│                       │                                             │
│                 OkHttp sync client                                 │
└───────────────────────┼─────────────────────────────────────────────┘
                        │  HTTPS, device bearer token
┌───────────────────────┼───────────────────────────── Rust server ────┐
│ Axum router ── auth ── sync / blobs / status / health               │
│        │                                                            │
│     SQLite (WAL)  +  content-addressed blobs under the data dir     │
└─────────────────────────────────────────────────────────────────────┘
```

## App

- `ui/` holds Compose screens and their Hilt ViewModels; `navigation/` maps
  routes to screens. UI state is immutable and every user-visible string lives
  in `res/values/strings.xml`. `ui/theme/` owns the pure-grey Light, Dark and
  OLED palettes, six OKLCH accents (blue default), the App/System font modes,
  and the app-wide glass material: the quiet-field backdrop, Haze blur on the
  panel/chrome tier only, tint-only sub/field/control tiers, and exact opaque
  rungs with per-bar hairline chrome when Glass effects is off. Settings
  appearance holds live theme preview cards, accent swatches, font cards and
  the Glass effects toggle.
- `data/db/` contains Room entities, DAOs and migrations at Room schema version
  5. The library is the source of truth for metadata, playlists, listening
  history, favourites and sync state.
- `data/library/` imports SAF folders into app-managed storage, rescans missing
  files and owns the exclusion list. `data/tags/` reads and writes tags through
  the vendored TagLib JNI bridge.
- `data/sync/` is the client: one configured server with ordered URLs, a
  Keystore-backed device token, revision-based pulls/pushes, conflict records,
  a full-mirror download queue and resumable blob transfers. The current pass
  writes its phase, file and byte counters to the `sync` DataStore so progress
  survives the app being closed. The track payload carries the favourite flag,
  so it follows the same revision rules and appears in the conflict inbox.
- `playback/` wraps Media3 ExoPlayer and a `MediaSessionService`; the queue,
  position, shuffle and repeat state survive process death. Queue is a
  bottom-navigation destination, and the mini player appears on detail routes,
  settings and search but not on Now Playing, Queue, the tag editor or
  onboarding. The queue screen shows the active shuffle order, and a reorder
  moves the media item instead of rebuilding playback.
- `data/backup/` writes the user-triggered app-data ZIP. Audio, sync setup,
  device identity and device-local exclusions are deliberately not included.
- `work/` schedules periodic sync and mirror work through WorkManager, and runs
  user-started syncs as a foreground job with a progress notification.

There is no analytics, telemetry or crash-reporting dependency, and no network
call happens until the user configures a server.

## Server

- `routes/` exposes `/health`, `/version` and the token-protected `/api/v1`
  endpoints. `auth.rs` hashes bearer tokens and enforces the per-IP failure
  limiter; tokens are never logged.
- `db.rs` and `migrations/` own the SQLite schema (schema version 2). Writes
  advance a global revision; clients pull changes after their cursor and push
  mutations with a base revision so conflicts can be detected.
- `blobs.rs` stores audio and artwork by SHA-256. Uploads are chunked and
  resumable; downloads support range requests. `gc.rs` purges expired uploads,
  trash and unreferenced blobs.
- `backup.rs` writes and restores a validated tar.gz of the manifest, SQLite
  snapshot and blob tree.
- `config.rs` reads the `LETHE_*` environment variables documented in
  [`server.md`](server.md).

## Data and failure model

The app remains fully usable with no server. A missing or corrupt local file is
marked unavailable, skipped without stalling playback, and can be downloaded
again; the library keeps its metadata. Sync is last-writer-wins per field with
a conflict inbox for concurrent edits, and playlist order conflicts are
resolved as a whole. Every transfer is verified against its SHA-256 before it
is used.

## Operations

- Release process: [`release.md`](release.md)
- Server deployment and recovery: [`server.md`](server.md)
- Accessibility floor: [`accessibility.md`](accessibility.md)
- Third-party licenses: [`licenses.md`](licenses.md)
