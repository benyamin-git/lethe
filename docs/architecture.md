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
  and the app-wide glass material: the quiet-field backdrop whose pool follows
  the active accent's theme primary at fixed per-theme alphas, Haze blur on the
  panel/chrome tier only, tint-only sub/field/control tiers, and exact opaque
  rungs with per-bar hairline chrome when Glass effects is off. Settings
  appearance holds live theme preview cards, accent swatches, font cards and
  the Glass effects toggle; Settings cards use a uniform 16 dp vertical gap.
  `ChromeScreen` pins full-bleed glass chrome behind the status bar on every
  shell screen (Onboarding keeps its own non-glass full-screen flow), with
  content scrolling underneath and detail/secondary pages using one scrolling
  surface (detail track lists use lazy panel rows); `SelectionHeaderContent`
  pins selection chrome above the bottom `SelectionBar`.
- `data/db/` contains Room entities, DAOs and migrations at Room schema version
  6. The library is the source of truth for metadata, playlists, listening
  history, favourites, the device-local download queue/history and sync state.
- `data/library/` imports SAF folders into app-managed storage, rescans missing
  files and owns the exclusion list. `data/tags/` reads and writes tags through
  the vendored TagLib JNI bridge.
- `data/download/` owns the on-device YouTube downloader: URL validation, the
  Chaquopy bridge to Python 3.13 + pinned yt-dlp/EJS, FFmpegKit Audio
  conversion/remuxing, best-effort thumbnail fetching, metadata/path mapping
  and library import. Flow: link fetch (yt-dlp preview + EJS) → selection →
  Room queue (`DownloadWorker`) → yt-dlp audio → FFmpegKit convert/remux →
  TagLib embed when enabled → hash/dedupe/import → sync queue. Downloads use
  public links only (no account or cookies);
  the Room-persisted queue runs up to two concurrent foreground WorkManager
  pipelines, preserves rows through system/network interruptions so they
  resume from the start, retries transient network failures once, pauses when
  `StoragePreflight`'s 256 MB margin is short, and keeps Recent local. The
  latest batch's completed rows stay available for exact Active/Downloaded
  summaries while Recent shows the newest 20. Original audio is remuxed to
  M4A/Opus when possible or converted to Opus 160. Files embed tags/cover
  through TagLib when enabled, then hash, dedupe/link and enter the same
  library invariants and sync queue as other imports.
- `data/sync/` is the client: one configured server with ordered URLs, a
  Keystore-backed device token, revision-based pulls/pushes, conflict records,
  a full-mirror download queue and resumable blob transfers. The current pass
  writes its phase, file and byte counters to the `sync` DataStore so progress
  survives the app being closed; per-file upload/download activity and the
  missing-blob plan stay in memory and feed the server page's live indicators.
  The track payload carries the favourite flag and optional `youtube_id`, so
  both follow the same revision rules; absent `youtube_id` fields from older
  clients preserve the stored value, and the conflict inbox hides it from
  editable fields.
- `playback/` wraps Media3 ExoPlayer and a `MediaSessionService`; the queue,
  position, shuffle and repeat state survive process death. Bottom destinations
  are Library, Queue, Playing (the Now Playing page), Stats and Settings (Now
  Playing centre);
  Now Playing is a top-level page with a standard header, a fit-to-height
  layout (16 dp padding/gaps, shrinking artwork with a 96 dp floor and scroll
  fallback only below it), Repeat in the timeline/controls dock and Tags before
  the favourite heart. The mini player appears on Queue and detail/settings/
  search routes but not on Now Playing, the tag editor, onboarding or while
  selecting. The queue screen shows the active shuffle order, and a reorder
  moves the media item instead of rebuilding playback.
- `data/backup/` writes the user-triggered app-data ZIP. Audio, sync setup,
  device identity and device-local exclusions are deliberately not included.
- `work/` schedules periodic sync and mirror work through WorkManager, runs
  user-started syncs as a foreground job with a progress notification, and
  runs the persisted YouTube download queue in a foreground `dataSync` worker
  with its own `downloads` notification and Cancel all action.

There is no analytics, telemetry or crash-reporting dependency. The app
contacts YouTube only when the user fetches or downloads a link; no YouTube
account, cookies or telemetry are used, and no Lethe server is contacted until
the user configures one.

## Server

- `routes/` exposes `/health`, `/version` and the token-protected `/api/v1`
  endpoints. `auth.rs` hashes bearer tokens and enforces the per-IP failure
  limiter; tokens are never logged.
- `db.rs` and `migrations/` own the SQLite schema (schema version 3). Writes
  advance a global revision; clients pull changes after their cursor and push
  mutations with a base revision so conflicts can be detected. Tracks carry a
  nullable indexed `youtube_id`; pull includes it when present and missing
  fields preserve the stored value.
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
