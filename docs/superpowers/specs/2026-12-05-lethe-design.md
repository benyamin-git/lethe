# Lethe — Design Spec

**Status:** Final
**Date:** 2026-12-05

## Objective / why

Lethe is a personal, offline-first Android music library and player with an optional self-hosted Rust sync server. It exists so one person can own their music files, metadata, playlists and listening history outright: playback never depends on a network, the library is a full local mirror, and sync runs through a small Docker container on hardware they control. There are no accounts, no telemetry, no third-party cloud, and no feature that treats the listener's data as someone else's asset.

The name is *LEE-thee*. The UI direction is **Quiet Current** — house tokens, JetBrains Mono, compact density, artwork-first layouts, one blue accent, and solid accent fills for selected controls. The ten approved states are the visual reference; the launcher icon is the Old Persian *la* sign `𐎾` in the Quill-family monochrome treatment.

## Success criteria / definition of done

1. **Offline playback.** A fresh install can import a folder through the Android folder picker and play a track in airplane mode, with no server configured.
2. **Library scale.** A 10,000-track / 1,000-album library opens warm in under one second, returns first search results in under 200 ms on a mid-range 2022 phone, and scrolls without jank.
3. **Tag editing.** Single and bulk edits save instantly to the local database; “Write tags to file” rewrites MP3, FLAC, M4A, OGG and Opus files through TagLib, updates the canonical blob hash, and re-syncs the new file.
4. **Playlists and queue.** Create, rename, describe, add, remove, reorder and delete playlists; warn on duplicate tracks; restore the queue, current track, position, shuffle and repeat across app restarts; save a queue as a playlist.
5. **Stats and recap.** Qualifying plays and skips are recorded locally; the dashboard supports year and all-time ranges; Year in Review has five pages and shares the current page as an image; raw events export as JSON and aggregates as CSV.
6. **Two-device sync.** Two Android devices converge on metadata, playlists, listening history and audio; conflicts appear in an inbox and are resolved per field (or per playlist for ordering); deletes and restores behave as specified.
7. **Full mirror.** Each device keeps the full library by default, verifies SHA-256 on every transfer, pauses downloads with a persistent warning when space is short, and supports explicit per-track or per-album exclusions.
8. **Server operations.** The server runs from `docker compose`, listens on host port 7412, serves `/health` and `/version`, mints and revokes per-device tokens, applies migrations automatically, enforces file/quota limits, and backs up/restores SQLite plus blobs.
9. **Privacy and security.** No analytics or crash-reporting SDK; tokens are Keystore-backed on device and SHA-256-hashed on the server; plain HTTP requires confirmation and a persistent warning; logs never contain tokens or request bodies.
10. **Design and accessibility.** The ten approved mockup states are implemented in Light, Dark and OLED; the launcher icon and splash follow the approved sheet; the house accessibility floor is met.
11. **Release.** CI produces a signed universal `Lethe-vX.Y.Z.apk` and a multi-arch `ghcr.io/benyamin-git/lethe-server:vX.Y.Z` image, with versioned asset filenames and changelog-based notes.
12. **Recovery.** An app-data archive round-trips metadata, playlists, history and settings on a fresh install; a server backup round-trips SQLite and blobs.

## Scope

### In scope

- Kotlin + Jetpack Compose Android app, minSdk 29, targetSdk 37, English-only UI with externalized strings.
- Fully offline playback from an app-managed library in external app storage.
- SAF folder import, preserved relative folder paths, manual rescan, and export of the library with current tags baked in.
- Single-track and bulk metadata editing for title, artist, album, album artist, year, track, disc, genre, composer, comment and artwork.
- Explicit “Write tags to file” via a vendored TagLib 2.3.2 JNI wrapper.
- Library navigation by Home, Songs, Albums, Artists, Genres, Playlists and Folders; album/artist/genre detail pages; instant grouped search with recent searches.
- Playlists, full-screen reorderable queue, queue persistence, explicit shuffle and repeat modes, save queue as playlist.
- Listening analytics: qualifying plays, skips, local aggregation, year/all-time dashboard, top lists, streaks, heatmap, Year in Review and sharing.
- Local app-data backup/restore and stats export.
- Rust sync server: Axum + Tokio, SQLite in WAL mode, content-addressed audio and artwork blobs, per-device tokens, revision-based REST sync, conflict inbox support.
- Full file sync: automatic upload of new imports, automatic full-mirror downloads, exclusions, storage preflight, resumable transfers, hash verification, 30-day trash and GC.
- Docker packaging, GHCR image, GitHub Releases APK, CI, docs, license and security policy.
- Light, Dark and OLED themes; System default; responsive single-pane layouts; approved launcher icon and splash.

### Non-goals (explicitly out)

Android Auto, home-screen widgets, equalizer/DSP, lyrics, Chromecast, Wear OS/TV, podcasts/audiobooks, smart playlists, streaming playback, sleep timer, playback speed, crossfade, sample-accurate gapless, M3U/CUE import or export, multiple audio variants per track, multi-value tags, custom playlist covers, custom TLS certificate import or pinning, QR-code onboarding, real-time push/WebSocket sync, tablet two-pane layouts, non-Android clients, telemetry/crash SDKs, Play Store or F-Droid distribution, multi-user server accounts, and scrobbling to third-party services.

## Decision log

| # | Decision | Rationale | Status | Source |
| --- | --- | --- | --- | --- |
| D1 | Project name: Lethe | User choice | decided | user |
| D2 | Repo at ~/dev/lethe; app + server in one monorepo | User choice | decided | user |
| D3 | Public GitHub project | User choice | decided | user |
| D4 | Android-only v1 | User choice | decided | user |
| D5 | Fully offline playback; music files stored on device | User requirement | decided | user |
| D6 | Optional self-hosted sync; one server per client; multiple ordered URLs per server; server-generated non-expiring token | User requirement | decided | user |
| D7 | Rust backend, lightweight and fast | User requirement | decided | user |
| D8 | Server shipped as a Docker container | User requirement | decided | user |
| D9 | v1 scope: offline player, single/bulk tag editing, playlists and queue, listening stats, Rust sync server | User choice | decided | user |
| D10 | UI direction "Quiet Current"; 10 states in Light/Dark/OLED approved | User approval 2026-12-05 | decided | user |
| D11 | Superseded by D18: audio files now sync through the server as well as metadata, playlists and history | Original metadata-only requirement changed by the user | superseded | user |
| D12 | Listening stats are user-owned, always available on-device, and synced across devices | User requirement | decided | user |
| D13 | Mockup copy is English-only | User choice | decided | user |
| D14 | Plan covers full v1, phased | User choice | decided | user |
| D15 | Android app: Kotlin + Jetpack Compose; Media3 for playback | Best match for approved UI, native media/storage APIs, offline performance | decided | user |
| D16 | minSdk 29 (Android 10); target latest stable SDK | Modern scoped storage with broad-enough reach | decided | user |
| D17 | English-only v1 with all strings externalized | Public-project audience; Persian/RTL can come later | decided | user |
| D18 | Full file sync in v1: the server stores audio files, and devices sync them; metadata, playlists and history also sync | User chose full file sync after the conflict with D5/D11 was flagged | decided | user |
| D19 | Distribute signed APK via GitHub Releases and a multi-arch server image via GHCR | Matches self-hosted public-repo distribution | decided | user |
| D20 | MIT license for the monorepo | Simple, permissive, appropriate for a public personal project | decided | user |
| D21 | Playback is download-first and offline: a track must be on the device before it plays; the server is the sync source | Preserves the offline-first requirement after file sync was added | decided | user |
| D22 | Every device mirrors the full library by default; explicit per-track/album exclusions are allowed via "Remove from this device" (revised after D116) | Keeps the full mirror predictable while allowing space recovery | decided | user |
| D23 | New local files auto-upload on sync; identical content deduplicated by hash | Keeps the server mirror complete with minimal user effort | decided | user |
| D24 | Deleting asks "this device" or "everywhere"; server keeps a 30-day trash | Prevents accidental irreversible loss | decided | user |
| D25 | Tag edits are hybrid: DB metadata saves instantly; an explicit "write tags to file" action rewrites the file and re-uploads it | Keeps editing fast while allowing portable file tags | decided | user |
| D26 | Local audio lives in an app-managed external directory; users can import folders via SAF at any time and export/copy the full library to a visible folder on demand | Keeps sync/tag writes simple while preserving user ownership and portability | decided | user |
| D27 | If a device lacks space for the full mirror, pause new downloads, keep existing files playable, and show a persistent warning | Protects playback and never silently deletes files | decided | user |
| D28 | Room + KSP for the local database | Standard Compose/SQLite stack with Flow and migrations | decided | user |
| D29 | MVVM + Hilt + repository layer with screen-level immutable UiState | Clean boundaries, testable, minimal ceremony | decided | user |
| D30 | TagLib via JNI for explicit tag writes | Broad, mature format support; native build accepted | decided | user |
| D31 | WorkManager schedules sync; long transfers run in a foreground worker with progress | Survives app close and respects Android background limits | decided | user |
| D32 | Toolchain: JDK 21 must be installed for Gradle; Android SDK, Rust 1.98 and Docker are already present | Plan includes a toolchain setup/verification step | decided | environment |
| D33 | Server host port 7412 (next free in the 7400–7499 policy range), documented and registered for the home deployment | Confirmed by user; matches the personal-project port policy | decided | user |
| D34 | Axum + Tokio for the server | Lean, testable, strong SQLx fit | decided | user |
| D35 | SQLite in WAL mode for metadata; content-addressed audio blobs on a mounted filesystem volume | Lightweight single-binary deployment | decided | user |
| D36 | REST sync with server-assigned revisions, cursor pulls and idempotent pushes | Simple, small payloads, fits a single-user library | decided | user |
| D37 | Per-device, never-expiring bearer tokens minted by the server CLI; individually revocable | Isolates devices and sync cursors | decided | user |
| D38 | Resumable content-addressed HTTP for audio transfers; SHA-256 verification and Range downloads | Dedupe, resumability and integrity without an extra service | decided | user |
| D39 | Sync conflicts are surfaced to the user; no silent last-write-wins | User chose "ask user" over automatic resolution | decided | user |
| D40 | Conflicts appear in a Sync conflicts inbox with a count badge; background sync never blocks on them | Works with background sync and keeps playback uninterrupted | decided | user |
| D41 | Conflict resolution is per field with a mine/server diff and keep-all shortcuts | Preserves non-conflicting edits | decided | user |
| D42 | Delete-vs-edit conflicts are surfaced in the inbox; the user chooses restore or confirm deletion | No silent destructive default | decided | user |
| D43 | Tracks have permanent UUIDs, derived as UUIDv5 from the first imported file's SHA-256; tag rewrites keep the ID | Stable identity across tag edits and devices; same audio converges | decided | user |
| D44 | Exact file hashes dedupe automatically; same-tag files with different audio stay separate until manually merged | Avoids false merges from bad tags | decided | user |
| D45 | One canonical audio blob per track; a second candidate goes to the conflict inbox; the old blob stays in trash | Keeps the full mirror lean and recoverable | decided | user |
| D46 | Artist, album and genre pages are derived from track tags; bulk edits update matching tracks | Simpler than normalized entities and sync-friendly | decided | user |
| D47 | Deleting a track everywhere removes it from playlists; confirm with the affected playlist count | Clean lists, as chosen by the user | decided | user |
| D48 | Raw play events are stored and synced; stats and Year in Review aggregate on-device | Detailed, user-owned history without server-side analytics | decided | user |
| D49 | Resolved by D58: listening history for deleted tracks is retained, so no separate purge policy is needed | User chose to keep history | superseded | user |
| D50 | Tapping a song queues the visible list starting at that song | Preserves list context and matches the queue UI | decided | user |
| D51 | Shuffle randomizes the current queue once; disabling restores the original order | Explicit mode with a reversible queue | decided | user |
| D52 | Repeat modes: off, all, one | Standard player behavior | decided | user |
| D53 | Queue, current track, playback position, shuffle and repeat state persist across restarts; starts paused | Resume where the user left off | decided | user |
| D54 | Gapless is best-effort only; no sample-accurate guarantee or crossfade | User does not require gapless | decided | user |
| D55 | Missing or corrupt local files are marked unavailable, skipped, and offered a re-download | Keeps playback moving without hiding the problem | decided | user |
| D56 | A play counts at 50% of duration or 4 minutes, whichever comes first | Standard scrobble rule; skips excluded | decided | user |
| D57 | Record qualifying plays and skip events with positions | Enables completion and skip insights without full telemetry | decided | user |
| D58 | Listening history for deleted tracks is retained and marked with the title | User-owned history survives deletion | decided | user |
| D59 | Store UTC plus the device offset at play time; stats group by local day | Correct daily/weekly/yearly boundaries | decided | user |
| D60 | Stats export: raw events as JSON, aggregates as CSV | Full fidelity plus spreadsheet use | decided | user |
| D61 | Year in Review sharing renders an image and uses the Android sharesheet | No network or social SDK | decided | user |
| D62 | Import/play/tag-write formats: MP3, FLAC, M4A, OGG/Opus; WAV plays with best-effort tag writes | Core formats with reliable TagLib support | decided | user |
| D63 | Tag editor fields: title, artist, album, album artist, year, track, disc, genre, composer, comment, artwork; single-value | Approved set; multi-value deferred | decided | user |
| D64 | Artwork: read embedded covers; replace with JPEG/PNG up to 10 MB; store as a blob; write back on tag write/export | User-owned, portable artwork | decided | user |
| D65 | Folder import copies files into the app library, hashes/dedupes, then uploads; source files untouched | Keeps the app-managed mirror intact | decided | user |
| D66 | Library export bakes current metadata into the copies; server blobs remain untouched | Exported files are useful outside Lethe | decided | user |
| D67 | "Write tags to file" rewrites via TagLib, makes the new SHA-256 the canonical blob, re-uploads, and other devices re-download | Portable tags without blocking normal edits | decided | user |
| D68 | Search tab: instant grouped results across songs, albums, artists, playlists and genres; recent searches stored locally | Fast, familiar library search | decided | user |
| D69 | Track lists have Title/Artist/Album/Date added/Duration sorts and genre, format, availability filters; choices persist per view | Core controls without a filter builder | decided | user |
| D70 | Incremental library scan at launch and after import/export, plus a manual "Rescan library"; missing files are flagged | Fresh library without constant foreground scanning | decided | user |
| D71 | Album, artist and genre detail pages with artwork header, Play/Shuffle, metadata and track list | Complete library navigation | decided | user |
| D72 | Multi-select in every track list; album/artist grids remain single-tap | Bulk editing reachable wherever tracks appear | decided | user |
| D73 | Bulk edit patches only touched fields, with explicit clear controls and a track-count confirmation | Prevents accidental data loss | decided | user |
| D74 | Library Home has fixed sections: Continue, Playlists, This week, Recently added, with See All/Stats links and a time-based greeting | Matches the approved mockup and avoids customization scope | decided | user |
| D75 | Imports preserve their relative folder path; the Folders tab browses that tree and can play or shuffle a folder | Keeps folder organization meaningful after copying | decided | user |
| D76 | Playlists support empty creation, creation from a selection, name/description editing, add/remove/reorder, and confirmed deletion | Full basic playlist management | decided | user |
| D77 | Duplicate tracks in a playlist are allowed after a warning | Flexible lists without silent duplication | decided | user |
| D78 | Playlist covers are an automatic mosaic of up to four distinct album covers; no custom cover upload | Zero-maintenance covers matching the mockup | decided | user |
| D79 | Queue supports drag reorder, remove, clear, jump to track, and save as a new playlist | Complete queue control | decided | user |
| D80 | Automatic sync on start, edits, imports and network return, plus a 15-minute periodic worker, manual Sync now, and a foreground worker for transfers | Keeps the mirror current without a persistent connection | decided | user |
| D81 | Metadata syncs on any network; audio transfers use unmetered networks by default, with metered/roaming toggles and pause/resume | Protects mobile data while keeping metadata fresh | decided | user |
| D82 | URLs are tried in priority order, stick to the last working URL, and higher-priority URLs are retested periodically | Fast failover with predictable preference | decided | user |
| D83 | Sync setup uses manual server name, URLs, device token and device name, with Test connection and later URL management | Smallest v1 onboarding surface | decided | user |
| D84 | Accept system-trusted HTTPS or plain HTTP with a persistent warning; no custom certificate import in v1 | Supports LAN and Tailscale/reverse-proxy setups | decided | user |
| D85 | Server hosts one library; any valid device token has full read/write access; CLI mints and revokes tokens | Matches the single-user, one-server-per-client model | decided | user |
| D86 | Server configured by environment variables; docker-compose example with a persistent volume | Simple, standard self-hosting | decided | user |
| D87 | Server listens on 8080 in-container, host port 7412 in the documented deployment | Confirmed personal-project port | decided | user |
| D88 | `lethe-server backup` / `restore` produce a consistent archive of SQLite plus blobs; scheduling left to the operator | Reliable backups without a scheduler in the server | decided | user |
| D89 | Trash and unreferenced blobs are purged after 30 days by a daily job; manual `gc` also exists | Recovery window with bounded storage | decided | user |
| D90 | Structured stdout logs, configurable level, `/health` and `/version`; tokens and bodies never logged | Diagnosable without leaking secrets | decided | user |
| D91 | Embedded migrations run automatically at startup in a transaction; semver images; no downgrades | Smooth self-hosted upgrades | decided | user |
| D92 | First run is a skippable three-step onboarding: welcome, import music, optional server connection | Friendly without forcing sync | decided | user |
| D93 | Theme follows the system by default; Settings offers System, Light, Dark and OLED, stored per device | Matches the approved themes and user control | decided | user |
| D94 | Playback uses a Media3 MediaSessionService with foreground notification, lock screen, Bluetooth/headset controls and audio focus | Standard Android playback integration | decided | user |
| D95 | Settings uses grouped sections: Library, Playback, Sync, Appearance, Data & About | Scales without a flat list | decided | user |
| D96 | No analytics or crash-reporting SDK; local debug logs with opt-in manual export only | Matches the no-telemetry, user-owned-data requirement | decided | user |
| D97 | Settings can export and import a full app-data archive independent of the server | Protects offline-only users and eases migration | decided | user |
| D98 | Application ID: `dev.benyamin.lethe` | Clean permanent namespace | decided | user |
| D99 | Tests: unit tests for repos/tags/stats/sync, Compose UI tests for core flows, Rust integration tests, and a manual release checklist | Useful confidence without heavy golden-test maintenance | decided | user |
| D100 | CI: PR lint/unit/Rust checks; tag pipeline builds signed APK, multi-arch GHCR image and GitHub Release; emulator smoke tests nightly/manual | Fast PRs with reliable releases | decided | user |
| D101 | Release artifacts: universal signed `Lethe-vX.Y.Z.apk` and `ghcr.io/benyamin-git/lethe-server:vX.Y.Z` | Simple installation and updates | decided | user |
| D102 | Unified SemVer for app and server, starting 0.1.0 and reaching 1.0.0 at v1; tags `vX.Y.Z`; one changelog | Clear compatibility across the monorepo | decided | user |
| D103 | Trunk-based main, conventional commits, PR/issue templates, Dependabot, SECURITY.md, CHANGELOG, CI badges | Standard public-repo hygiene | decided | user |
| D104 | Server stores only SHA-256 hashes of device tokens; the full token is shown once at mint time | Limits damage from database exposure | decided | user |
| D105 | Room database in app-private storage; sync token in Keystore-backed storage | Standard Android protection without SQLCipher cost | decided | user |
| D106 | Revoked token stops sync with a "Reconnect this device" prompt; local data stays usable | Non-destructive recovery | decided | user |
| D107 | Server limits: 1 GB per file and an optional total quota via env var; no automatic client deletion | Prevents disk exhaustion without surprising data loss | decided | user |
| D108 | Pushes carry the last seen revision; a mismatch returns the current record, queues a per-field conflict, and sync continues | Catches conflicts without blocking unrelated changes | decided | user |
| D109 | Verify SHA-256 after upload and download; retry a failed download once, then mark unavailable | Detects corruption without periodic full scans | decided | user |
| D110 | Stats ranges: current/previous years plus All time; default current year; recap shares the selection | Historical browsing without a custom-range picker | decided | user |
| D111 | The summary chip compares the selected period with the preceding equal-length period; shows "not enough data" when absent | Meaningful trend without goals | decided | user |
| D112 | Top 5 leaderboards inline; See All shows a ranked top 50 per category | Useful depth without a wall of rows | decided | user |
| D113 | Streak = consecutive local days with a qualifying play; dashboard shows current, recap shows longest in the selected year | Clear, motivating definition | decided | user |
| D114 | Year in Review has five fixed swipeable pages; Share exports the current page as an image | Matches the approved story layout | decided | user |
| D115 | A recap exists for any year with at least one qualifying play; otherwise an empty state | Low threshold and no dead-end | decided | user |
| D116 | "Remove from this device" creates an explicit per-track/album exclusion; the file stays on the server and is not auto-downloaded; Sync settings lists exclusions and offers Restore full mirror | Resolves the full-mirror vs device-delete contradiction | decided | user |
| D117 | Untagged imports fall back to filename as title, parent folder as album and "Unknown Artist"; all fields remain editable | Graceful import without rejecting files | decided | user |
| D118 | Queue and playback position are device-local and not synced | Avoids queue conflict rules; only metadata, playlists and history sync | decided | user |
| D119 | Performance target: 10,000 tracks / 1,000 albums on a mid-range 2022 phone; warm library open <1s, search <200ms, no list jank | Ambitious but achievable with Room paging and indexing | decided | user |
| D120 | Accessibility floor: 48dp targets, TalkBack labels, dynamic type to 200%, AA contrast, reduced motion, no color-only state | Matches the house floor without a full WCAG audit phase | decided | user |
| D121 | Implementation order: foundation/player → library/tags → playlists/queue → stats/recap → metadata sync/conflicts → file sync/full mirror → polish/release | Offline-first phases with integration before file sync | decided | user |
| D122 | Approved Sync mockup updated for full file sync (copy, audio-files and conflicts rows) and shots regenerated; commit 79bc10e | Keeps the approved artifacts consistent with v1 scope | decided | user |
| D123 | New track IDs are UUIDv5 values derived from SHA-256; the ID survives tag rewrites, and duplicate imports across devices converge | Stable identity and automatic duplicate convergence | decided | user |
| D124 | Manual merge keeps the chosen metadata/blob, moves play events and playlist entries to the survivor, and soft-deletes the loser with its blob in trash | Preserves history and lists through a merge | decided | user |
| D125 | Play events store metadata snapshots; stats use live metadata when the track exists and snapshots for deleted tracks | Corrections apply to past stats, deleted tracks stay labeled | decided | user |
| D126 | Importing an app-data archive replaces local metadata, playlists, history and settings after explicit confirmation; audio is re-downloaded or re-imported | Predictable restore without merge complexity | decided | user |
| D127 | A playlist's ordered items are one sync record; concurrent reorders create one whole-playlist conflict with two orderings | Simple, predictable conflict resolution | decided | user |
| D128 | Launcher icon: Old Persian la sign 𐎾 (U+103BE) in the Quill-family monochrome treatment — white glyph on a near-black tile, themed monochrome layer, blue in-app mark | Matches the Quill family and Lethe's initial; sign sheet approved | decided | user |
| D129 | Responsive single-pane layout: resizes and rotates gracefully, width-capped on tablets; no tablet two-pane redesign in v1 | Meets Android 17 resizability without extra layouts | decided | user |
| D130 | Weekly stats, streaks and the heatmap follow the device locale's first day of week | Matches user expectation across regions | decided | user |
| D131 | Unresolved conflicts appear in Settings > Sync, as a badge on the Settings nav item, and as a dismissible Library Home banner | User wants them visible without blocking playback | decided | user |
| D132 | Plain-HTTP URLs require a one-time confirmation and show a persistent "Insecure HTTP" chip in Sync settings | Warns without nagging on every screen | decided | user |
| D133 | Server URLs may include an optional path prefix (for example https://host/lethe); trailing slashes are normalized | Supports reverse-proxy subpath deployments | decided | user |
| D134 | App-data backup is a plain ZIP with a warning that it contains listening history; no password encryption in v1 | Simple, portable backup; user controls where it is stored | decided | user |
| D135 | Device management in the app is count plus last sync only; tokens are minted and revoked via the server CLI | Keeps the app UI lean | decided | user |
| D136 | Splash screen centers the la glyph on the themed app background, no tile | Consistent with the approved icon family | decided | user |
| D137 | Library Home Continue shows recently played albums across synced devices, falling back to recently added when history is empty | Uses synced history without extra UI | decided | user |
| D138 | Icon sheet and chosen launcher direction recorded in docs/mockups/decisions.md; commit af6e7e0 | Keeps design artifacts and decisions together | decided | user |
| D139 | v1 non-goals: Android Auto, widgets, EQ/DSP, lyrics, Chromecast, Wear OS/TV, podcasts/audiobooks, smart playlists, streaming, sleep timer, playback speed, crossfade, gapless guarantee, M3U/CUE, multiple audio variants, multi-value tags, custom playlist covers, custom TLS certificates, QR onboarding, real-time push, tablet two-pane, non-Android clients, telemetry, Play Store/F-Droid | Only cloud file sync was added from the extras list | decided | user |
| D140 | Monorepo layout: Gradle root at repo root, app/ and server/ side by side | Open the repo directly in Android Studio; simple commands | decided | user |
| D141 | Android HTTP stack: OkHttp 5 + kotlinx.serialization | Direct Range/chunk control and lean dependencies | decided | user |
| D142 | Track lists use Paging 3 over Room | Flat memory and proven scale at 10k tracks | decided | user |
| D143 | Search uses Room FTS virtual tables over indexed normalized text | Fast prefix and ranked search | decided | user |
| D144 | Vendor TagLib 2.3.2, build shared libraries per ABI with CMake/NDK, and write a minimal JNI wrapper | Control, licensing clarity, no unaudited binding | decided | user |
| D145 | Room 3.0.3 with androidx.room3 artifacts and KSP-only codegen | Current major for a new app | decided | user |
| D146 | The Playback settings group holds two device-local toggles: pause when headphones disconnect (default on) and keep the screen on in Now Playing (default off) | Fills the approved group with standard behavior without adding a non-goal | decided | user |

## Architecture

### System context

```
┌──────────────────────────────┐        ┌──────────────────────────────┐
│ Android app                  │        │ Android app                  │
│ Room + Media3 + WorkManager  │        │ Room + Media3 + WorkManager  │
└──────────────┬───────────────┘        └──────────────┬───────────────┘
               │  HTTPS (or warned HTTP), priority URLs │
               └───────────────────┬────────────────────┘
                                   ▼
                    ┌──────────────────────────────┐
                    │ Lethe server (Docker)        │
                    │ Axum + SQLite + blob store   │
                    │ per-device tokens, revisions │
                    └──────────────────────────────┘
```

The device is always the playback source of truth. The server is a sync hub and a mirror, not a streaming service. A device can run with no server indefinitely; sync adds convergence, backup and multi-device continuity.

### Repository layout

```
.
├── AGENTS.md
├── CHANGELOG.md
├── LICENSE
├── README.md
├── SECURITY.md
├── settings.gradle.kts
├── build.gradle.kts
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── cpp/                 # TagLib JNI + CMake
│       │   ├── java/dev/benyamin/lethe/
│       │   └── res/
│       ├── test/
│       └── androidTest/
├── server/
│   ├── Cargo.toml
│   ├── Cargo.lock
│   ├── Dockerfile
│   ├── docker-compose.yml
│   ├── migrations/
│   ├── src/
│   └── tests/
├── third_party/
│   └── taglib/                      # vendored TagLib 2.3.2 source
├── docs/
│   ├── mockups/                     # approved design artifacts
│   ├── superpowers/specs/
│   ├── superpowers/plans/
│   └── server.md
├── scripts/
└── .github/
    ├── ISSUE_TEMPLATE/
    ├── workflows/
    └── dependabot.yml
```

### Toolchain baseline

These are the planning baselines. Exact versions are pinned in `gradle/libs.versions.toml` and `Cargo.lock`; patch/minor upgrades require green tests. Do not float major versions after v1 starts.

| Area | Baseline |
| --- | --- |
| JDK | 21 (Gradle runtime) |
| Kotlin | 2.2.10, AGP 9.5.2 built-in default; Compose and kotlinx.serialization compiler plugins 2.2.10 (no separate Kotlin Android plugin; KGP must not exceed the AGP 9.5 line) |
| Android Gradle Plugin | 9.5.2 |
| Gradle | 9.6 or newer |
| KSP | 2.2.10-2.0.2 (AGP 9.5.2 constrains KSP; do not bump independently) |
| Android SDK | compileSdk 37.2 (`compileSdk = 37`, `compileSdkMinor = 2`), targetSdk 37, minSdk 29 |
| Compose | BOM 2026.11.01, Material 3, Navigation Compose 2.10.2 |
| Splash / core | core-splashscreen 1.2.0 |
| Media3 | 1.11.1 |
| Room | 3.0.3 (`androidx.room3`, KSP) |
| Hilt / Dagger | 2.60.1; androidx.hilt 1.4.0 |
| WorkManager | 2.12.0 |
| Paging | 3.5.3 |
| DataStore | 1.3.0 |
| Networking | OkHttp 5.5.1, kotlinx.serialization 1.13.0 |
| Images | Coil 3.6.3 |
| Native tags | TagLib 2.3.2, NDK 28.2, CMake |
| Rust | 1.98, edition 2024 |
| Axum | 0.8.9 |
| Tokio | 1.x |
| SQLx | 0.9.1, SQLite bundled |
| Server support | serde, uuid, sha2, clap 4, tracing, tower-http |
| Container | multi-arch `linux/amd64`, `linux/arm64`; Debian slim runtime |

### Android app

**Package structure (`dev.benyamin.lethe`).**

- `ui/` — theme, shared components, navigation, screens and view models.
- `playback/` — `MediaSessionService`, player connection, queue mapping, playback state.
- `data/db/` — Room database, entities, DAOs, converters, migrations.
- `data/library/` — storage paths, SAF import/export, scanning, metadata extraction.
- `data/tags/` — TagLib bridge, tag diff/patch, artwork processing, tag writes.
- `data/sync/` — server config, token store, sync engine, sync API, conflict handling.
- `data/stats/` — play-event recorder, aggregation queries, recap generation, export.
- `data/backup/` — app-data archive writer/reader.
- `data/settings/` — DataStore preferences for theme, network policy, onboarding, recent searches.
- `work/` — WorkManager workers for sync, uploads, downloads, tag writes, export.
- `di/` — Hilt modules.
- `util/` — hashing, clock, UUIDv5, file helpers, formatting.

**UI architecture.** MVVM with Hilt, repository boundaries and screen-level immutable `UiState` exposed as `StateFlow`. Compose screens collect state and send events to view models. No Android or database types leak into composables. Navigation is Navigation Compose over a sealed destination graph. Paging 3 feeds large lists.

**Local storage.**

- Audio: `getExternalFilesDir(Environment.DIRECTORY_MUSIC)/library/<import-root>/<relative-path>`. App-private to Lethe; no broad storage permission; survives normal app updates but not uninstall.
- Artwork: content-addressed files under `files/artwork/<sha256>`; track rows reference the hash.
- Database: Room in app-private storage; no SQLCipher.
- Preferences: DataStore.
- Sync token: Android Keystore-backed AES-GCM encrypted value; never in logs, Room or backups.
- Queue and player state: Room tables, device-local.

**Room entities.**

- `tracks` — `id` (UUIDv5 string, PK), `title`, `artist`, `album`, `albumArtist`, `year`, `trackNo`, `discNo`, `genre`, `composer`, `comment`, `durationMs`, `format`, `sampleRate`, `channels`, `bitRate`, `relativePath` (from the library root, e.g. `Root/Album/01 - Song.flac`), `filePath`, `fileSize`, `blobHash`, `artworkHash`, `importedAt`, `addedAt`, `updatedAt`, `lastPlayedAt`, `baseRevision`, `dirty`, `deletedAt`.
- `playlists` — `id` (UUID, PK), `name`, `description`, `createdAt`, `updatedAt`, `baseRevision`, `dirty`, `deletedAt`.
- `playlist_items` — `id` (UUID, PK), `playlistId`, `trackId`, `position` (fractional `Double`), `addedAt`.
- `play_events` — `id` (UUID, PK), `trackId`, `deviceId`, `playedAtUtc`, `offsetMinutes`, `durationMs`, `listenedMs`, `completed`, `skipped`, `titleSnapshot`, `artistSnapshot`, `albumSnapshot`, `genreSnapshot`, `artworkHashSnapshot`, `createdAt`, `synced`.
- `devices` — local device identity and last-known server device count/last sync.
- `conflicts` — `id`, `entityType`, `entityId`, `field`, `mineJson`, `serverJson`, `baseRevision`, `serverRevision`, `createdAt`.
- `exclusions` — `trackId`, `createdAt`; per-track rows, including rows created by an album action.
- `queue_items` — `id` (UUID), `trackId`, `originalPosition`, `shufflePosition`, `addedAt`; `player_state` — current item, position, shuffle, repeat, updatedAt.
- `folders` — import root, relative path, display name, track count.
- `sync_state` — server id/config reference, cursor, lastPullAt, lastPushAt, lastError.
- `blob_transfers` — hash, direction, offset, total, state, updatedAt.
- `blob_trash` — hash, reason (`tag_rewrite`, `delete`), createdAt, published; local pending trash that the sync engine clears after the server accepts the corresponding mutation.
- `track_fts` — FTS table over normalized title/artist/album/album artist/genre and playlist name search; maintained by triggers or transactional updates.

**Track identity.** New tracks derive `id = UUIDv5(namespace, sha256(fileBytes))`, where the namespace is the fixed project UUID `4637d1ef-eb91-5887-92c3-8b06d48fb983` = `UUIDv5(NAMESPACE_URL, "https://github.com/benyamin-git/lethe")`. The ID is permanent through tag rewrites; the blob hash changes. Two devices importing identical bytes produce the same ID and converge without a merge prompt. Files with different bytes — including the same audio with different tags — get different IDs and can be manually merged. A manual merge is the only way to combine two IDs.

**Playback.** Media3 `MediaSessionService` with a foreground notification, lock-screen/Bluetooth/headset controls and standard audio focus. Queue loads from Room. Tapping a track queues the visible list from that track. Shuffle randomizes once and restores the original order when disabled. Repeat cycles off/all/one. Queue, current track, position, shuffle and repeat persist; playback starts paused. Missing/corrupt files are marked unavailable, skipped and offered a re-download. Gapless is best-effort only.

**Background work.** WorkManager schedules expedited sync on start/edits/imports/network return and a 15-minute periodic sync. File transfers run in a foreground worker with progress. Long imports, tag writes, exports and backups are also workers. Work is unique and resumable; process death does not lose queue or transfer state.

**Tag pipeline.** TagLib reads and writes tags. Edits write to Room immediately as a patch; “Write tags to file” runs a worker that rewrites the file, computes the new SHA-256, moves the old blob to server trash (when synced), uploads the new blob, updates `blobHash`, and lets other devices download it. Artwork replacement accepts JPEG/PNG up to 10 MB and is written back on tag write and export. Format support: MP3, FLAC, M4A, OGG/Opus; WAV plays with best-effort tag writes.

**Import/export.** SAF folder picker copies files into the app library, preserving the path relative to the picked root; source files are untouched. The same relative path is stored in `relativePath` and synced, so another device's full mirror reproduces the folder tree. Exact hashes dedupe; identical files are skipped. Embedded tags are read; missing title falls back to filename, missing album to parent folder, missing artist to “Unknown Artist.” Export writes current metadata into copies in a user-picked folder; server blobs are untouched. A manual rescan runs at launch and on demand; missing files are flagged.

### Server

**Runtime.** Axum 0.8 on Tokio, SQLx 0.9 with bundled SQLite in WAL mode. One process, one library, one data directory. The container listens on `0.0.0.0:8080`; the documented host mapping is `7412:8080`. TLS terminates outside the container (Tailscale, reverse proxy, or an HTTPS terminator); plain HTTP is supported with an app warning.

**Storage.**

- `LETHE_DATA_DIR` (default `/data`) contains `lethe.db`, `blobs/`, `uploads/`, and `backups/`.
- Blobs are content-addressed: `blobs/<first2>/<next2>/<sha256>`; the hash is verified before publish.
- Metadata and blob references live in SQLite; no blob bytes in SQLite.
- Quota and per-file limits are enforced before accepting a chunk.
- Upload sessions live in `uploads/` with an expiry, offset and expected hash.

**Configuration (environment variables).**

| Variable | Default | Purpose |
| --- | --- | --- |
| `LETHE_BIND` | `0.0.0.0:8080` | Bind address |
| `LETHE_DATA_DIR` | `/data` | Database, blobs, uploads, backups |
| `LETHE_LOG` | `info` | `tracing` filter |
| `LETHE_MAX_FILE_BYTES` | `1073741824` (1 GiB) | Per-file limit |
| `LETHE_QUOTA_BYTES` | unset | Optional total blob quota |
| `LETHE_TRASH_DAYS` | `30` | Blob and upload trash recovery window |
| `LETHE_PUBLIC_URL` | unset | Optional display URL for docs/status |

**CLI.**

- `lethe-server serve` (default when no subcommand).
- `lethe-server token create --name <device>` — mints a 32-byte random token, prints it once, stores only SHA-256.
- `lethe-server token list` — device id, name, created, last seen; never the token.
- `lethe-server token revoke <device-id>` — immediate 401 for that device; other devices unaffected.
- `lethe-server backup --out <path>` — consistent SQLite snapshot plus blobs archive.
- `lethe-server restore --from <path>` — restore into an empty data directory; refuses to overwrite by default.
- `lethe-server gc` — purge expired uploads, expired trash and unreferenced blobs.
- `lethe-server doctor` — validate schema, blob references and free space (optional, read-only).

**Database.**

- `tracks` — stable track ID, tag fields, duration/format metadata, `relative_path`, `blob_hash`, `artwork_hash`, `created_at`, `updated_at`, `revision`, `deleted_at`.
- `playlists` — ID, name, description, timestamps, `revision`, `deleted_at`.
- `playlist_items` — stable item ID (allows duplicate tracks), playlist ID, track ID, fractional position.
- `play_events` — event ID, track ID, device ID, UTC time, offset, listened ms, completed/skipped, metadata snapshots, `created_at`, `revision`.
- `devices` — device ID, name, token SHA-256, created, last seen, last pull revision, revoked timestamp.
- `revisions` — global autoincrement revision, `entity_type`, `entity_id`, `op`, `mutation_id` (unique), `created_at`. This is the sync cursor source and idempotency ledger.
- `blobs` — hash, size, media type (audio/artwork), created, `deleted_at`.
- `uploads` — upload ID, hash, offset, temp path, expires.
- `blob_trash` — hash, reason, `deleted_at`, purge-after.
- `meta` — schema version and server identity.

Tombstones are retained so devices that sync later still learn about deletions; blobs are purged after `LETHE_TRASH_DAYS`. The queue and UI settings are not stored on the server.

### HTTP API

All application endpoints are under `/api/v1`; JSON is UTF-8 with RFC 3339 UTC timestamps. Errors use `{"code": "...", "message": "...", "details": {...}}` with conventional status codes. Authentication is `Authorization: Bearer <device-token>` except `/health` and `/version`.

| Method | Path | Auth | Purpose |
| --- | --- | --- | --- |
| GET | `/health` | no | Liveness and readiness; used by Docker healthcheck |
| GET | `/version` | no | Server version and API version |
| GET | `/api/v1/status` | yes | Library counts, device count, storage used/quota, current revision |
| GET | `/api/v1/sync?cursor=<rev>&limit=500` | yes | Paged changes after cursor, including tombstones |
| POST | `/api/v1/sync/push` | yes | Batch mutations with idempotency keys and base revisions |
| HEAD | `/api/v1/blobs/{sha256}` | yes | Blob existence and size |
| POST | `/api/v1/blobs/{sha256}/uploads` | yes | Create or resume an upload session |
| PATCH | `/api/v1/uploads/{upload-id}` | yes | Append a chunk using `Upload-Offset` |
| POST | `/api/v1/uploads/{upload-id}/complete` | yes | Verify hash and publish the blob |
| DELETE | `/api/v1/uploads/{upload-id}` | yes | Cancel an upload |
| GET | `/api/v1/blobs/{sha256}` | yes | Download; supports `Range` and `If-Range` |

**Pull.** Returns `{changes: [...], next_cursor, has_more}`. Changes are ordered by revision. A change references the current record or a tombstone; track and playlist changes include their full fields, playlist changes include ordered item IDs, and play events are append-only. The client applies idempotently and persists the cursor only after a successful batch.

**Push.** Body is `{mutations: [{mutation_id, entity_type, entity_id, op, base_revision, payload}]}`. Each mutation is applied in its own transaction; the response reports `applied`, `conflict` or `error` per item with the current server record and revision on conflict. A duplicate `mutation_id` returns the original result without reapplying. Track/playlist edits use `base_revision`; play events are append-only and deduped by event ID. A manual track merge is one `op: "merge"` mutation carrying the survivor ID, the resolved survivor fields and the chosen canonical blob hash; the server updates the survivor, moves play events and playlist items, soft-deletes the loser, trashes whichever blob is no longer referenced and records one revision.

**Conflict semantics.** A revision mismatch or a tombstone returns the current server state. The client stores a conflict and continues other mutations. Per-field conflicts are offered for track and playlist metadata; a track whose canonical blob changed on both sides surfaces a blob candidate conflict that keeps one hash and trashes the other; playlist ordering is one whole-playlist conflict with two orderings; delete-vs-edit asks the user to restore or confirm deletion. Resolution pushes a new mutation based on the current server revision.

**Blob transfer.** Uploads are resumable in 8 MiB chunks. `PATCH` returns the new `Upload-Offset`; a mismatched offset returns `409` with the current offset. `complete` verifies SHA-256 and rejects size/hash mismatches. Downloads use `Range`; the client verifies the hash after completion, retries once, then marks the track unavailable. Existing blobs are never re-uploaded. The server rejects paths that escape the blob root and validates `sha256` syntax before touching the filesystem.

### Sync behavior

- **Automatic sync** on app start, after local edits/imports, on network return, and via a 15-minute periodic worker; “Sync now” is always available. File transfers use a foreground worker.
- **Network policy:** metadata on any connection; audio uploads/downloads only on unmetered networks by default, with metered/roaming toggles. Transfers pause and resume.
- **URL selection:** ordered list, sticky to the last working URL, periodic retest of higher-priority URLs, per-URL test. URLs may include a path prefix; trailing slashes normalize.
- **Transport:** HTTPS with system-trusted certificates or HTTP with a one-time confirmation and persistent “Insecure HTTP” chip. No custom certificate import in v1.
- **Tokens:** per device, never expire, individually revocable. A revoked token stops sync with “Reconnect this device”; local data remains usable.
- **Full mirror:** every device downloads all canonical blobs by default. “Remove from this device” creates a per-track exclusion, keeps the server copy and skips future auto-download. Sync settings lists exclusions and offers “Restore full mirror.” A low-space preflight pauses new downloads, keeps existing files playable and shows a persistent shortfall warning.
- **Deletes:** “This device” removes the local file and adds an exclusion; “Everywhere” creates tombstones, removes playlist entries and deletes local files on other devices. The server keeps a 30-day trash for restore. Delete-vs-edit conflicts go to the inbox.
- **Tag writes:** a rewrite creates a new blob hash; the old blob moves to trash; the track record keeps its UUID; other devices replace their local file.
- **Merges:** a manual merge keeps the chosen metadata/blob, moves play events and playlist entries to the survivor, and soft-deletes the loser.

### Playback, queue and stats

**Play event lifecycle.** Starting a track creates a play event. Accumulated playback time (not seek position) determines qualification at `min(50% of duration, 4 minutes)`. Reaching the threshold marks the event as a qualifying play; stopping before it records a skip with the listened position. Completing the track marks it completed. Snapshots of title/artist/album/genre/artwork are stored at creation. Events are local-first and sync append-only.

**Stats.** Aggregates are computed on-device with indexed SQL. Dashboard ranges are the current year, previous years and all time. The summary chip compares the selected period with the immediately preceding equal-length period and shows “not enough data” when needed. Leaderboards show top 5 inline and top 50 on See All. Streaks are consecutive local days with a qualifying play; the dashboard shows the current streak, the recap the longest in the selected year. Weekly stats, streaks and the heatmap follow the device locale’s first day of week. Deleted tracks keep their history, labeled from snapshots; existing tracks use live metadata.

**Year in Review.** Five swipeable pages: total time, top artist, top song, top album, streak/summary. Any year with at least one qualifying play is available; otherwise an empty state. Share renders the current page to an image and opens the Android sharesheet. No network or social SDK.

**Exports.** Stats export writes raw events as JSON and a daily aggregate as CSV through SAF. The app-data archive is a plain ZIP of JSON manifests and artwork with a warning that it contains listening history; importing replaces local data after confirmation and excludes the device token and other device-local state.

### UI and navigation

**Bottom navigation:** Library, Search, Stats, Settings.

**Library tabs:** Home, Songs, Albums, Artists, Genres, Playlists, Folders.

**Approved states:** Library Home, Songs multi-select, Playlist detail, Now Playing, Queue, Tag editor, Bulk edit sheet, Stats dashboard, Year in Review, Sync setup. The approved screenshots are in `docs/mockups/shots/` and the direction is recorded in `docs/mockups/decisions.md`. Light, Dark and OLED are required. Selected segmented options, active library tabs, active bottom-nav destinations, checkboxes and switches use a solid accent fill with on-accent content. Now Playing uses full-width artwork and pinned secondary actions.

**New screens follow the same tokens:** onboarding, album/artist/genre/folder detail, search, settings, conflict inbox, storage/exclusions, backup/restore, export and about/licenses. No new design direction is introduced.

**Launcher icon and splash:** Old Persian la sign `𐎾` (U+103BE) from Noto Sans Old Persian, white on a near-black tile (`#0a0a0b`) in the Quill family, adaptive monochrome layer, and a blue in-app mark (`#7daeec` tile with `#00284a` glyph). Splash centers the glyph on the themed background. The icon sheet is `docs/mockups/icon.html` and `docs/mockups/shots/lethe-icon-sheet.png`.

**Responsive behavior:** phone-first single pane; rotation and resizing are supported; content is width-capped on tablets; no tablet two-pane redesign in v1.

**Conflict surfaces:** Settings > Sync shows a conflict count, the Settings bottom-nav item shows a badge, and Library Home shows a dismissible banner. Nothing blocks playback.

**HTTP warning:** a one-time confirmation when adding an HTTP URL, plus a persistent “Insecure HTTP” chip in Sync settings.

**Onboarding:** skippable welcome → import music → optional server connection → library.

**Settings:** grouped sections for Library (rescan, export, folders), Playback (pause when headphones disconnect, keep screen on in Now Playing), Sync (server, URLs, token/device name, network policy, storage, exclusions, conflicts), Appearance (System/Light/Dark/OLED), Data & About (stats export, app-data backup/restore, licenses, version).

**Accessibility floor:** 48dp touch targets, TalkBack labels, dynamic type to 200%, AA contrast, reduced-motion support, and no color-only state.

### Security and privacy

- **Tokens:** 32-byte random, base64url; printed once by the CLI; server stores only SHA-256; constant-time comparison; never logged. Device token encrypted with an Android Keystore key.
- **Transport:** system-trusted TLS or warned HTTP; no pinning/import in v1. Docs recommend Tailscale or a reverse proxy for remote access.
- **Server exposure:** one library, full read/write per valid token, no public signup, no CORS surface, bind configurable. Auth failures are rate-limited with a small backoff; request bodies for auth are not logged.
- **Input trust:** validate UUID/hash syntax, cap upload size and quota, reject path traversal, stream chunks to temp files, verify hashes before publish.
- **Privacy:** no telemetry, analytics or crash SDK; local debug logs with opt-in manual export; stats stay user-owned; app-data backups are plain and explicitly warned.
- **Licensing:** monorepo MIT. TagLib is LGPL-2.1/MPL-2.0; ship it as an unmodified shared library per ABI, include its license and build/source instructions in `NOTICE` and `docs/`, and avoid static linking. All other dependencies retain their licenses in the about screen.

### Performance

- **Android:** 10k tracks / 1k albums target; warm library open under 1s; first search results under 200 ms; Paging 3 keeps memory flat; FTS and indices back search/sort/filter; Coil caches artwork; avoid full-list composition and main-thread I/O; queue operations are O(1) or O(log n) with fractional positions.
- **Server:** SQLite WAL, indexed revision/foreign keys, 500-change pull pages, streaming blob I/O, no full-library scans per request. 10k tracks and 100k play events must remain responsive.
- **Battery:** no persistent socket; WorkManager minimum 15-minute periodic work; expedited work for user-visible changes; transfers in a foreground worker.

### Testing and release

- **Android:** unit tests for repositories, tag patching, stats thresholds/aggregation, sync conflict handling, UUIDv5 and backup archives; Compose UI tests for onboarding, library browsing, selection/bulk edit, playlist/queue, tag editor, stats/recap, conflict inbox and sync setup; instrumented tests for Room migrations, TagLib round-trips and Media3 playback.
- **Server:** Rust integration tests against a temporary SQLite + blob directory for auth, cursor pull, idempotent push, conflicts, tombstones, blob resume/hash/range, backup/restore and GC; `cargo fmt --check` and `cargo clippy -- -D warnings`.
- **Manual:** a per-release device checklist covering Light/Dark/OLED, TalkBack, rotation, airplane mode, low storage, revoked token, HTTP warning and two-device sync.
- **CI:** PR workflow runs Android lint/unit tests and Rust fmt/clippy/tests; tag workflow builds the signed universal APK, multi-arch GHCR image and GitHub Release; emulator smoke tests run nightly or manually.
- **Release:** unified SemVer `0.1.0` → `1.0.0`, tags `vX.Y.Z`, one changelog. Assets are `Lethe-vX.Y.Z.apk` and `ghcr.io/benyamin-git/lethe-server:vX.Y.Z`, with the version in every filename.

### Deployment

- `docker compose up -d` with a persistent named volume and `7412:8080`.
- Healthcheck calls `/health`; logs go to stdout; `/version` is public.
- Document reverse proxy/Tailscale TLS, plain-HTTP warning, backup/restore, token mint/revoke, quota, and upgrade (backup first; migrations run automatically; no downgrade).
- Register the home deployment in the dashboard config under the 7400s range as `lethe: 7412`, per the personal-project policy.
- GitHub repository: `benyamin-git/lethe`, default branch `main`; releases from tags.

## Risks + rollback

| Risk | Mitigation | Rollback |
| --- | --- | --- |
| Full file sync plus full mirror exhausts device or server storage | Preflight free space, pause with warning, per-track/album exclusions, server quota, 1 GB per-file limit | Disable file sync, keep metadata sync; remove exclusions or raise quota |
| TagLib native build fails on an ABI or format | Build shared libs early in Phase 1; fixture tests for every supported format; CI builds all ABIs | Ship the last good native build; hide “Write tags to file” behind a feature flag and keep DB-only editing |
| Room 3 or SQLx 0.9 major-version churn | Pin versions, migration tests, runtime SQLx queries, no speculative upgrades | Fall back to Room 2.8.5 or SQLx 0.8 with the same schema; keep API boundaries |
| Sync conflicts confuse or lose edits | Per-field diff, whole-playlist ordering conflict, delete-vs-edit prompt, inbox + banner, idempotency keys | Resolve from server state; keep local archive; disable sync without deleting local data |
| Server data loss or failed migration | WAL, transactional migrations, CLI backup/restore, 30-day trash, backup before upgrade | Restore the latest backup archive; start a fresh server and re-upload from a device |
| Device token lost or revoked | CLI re-mint, “Reconnect this device,” local data untouched | Mint a new token and re-enter it; revoke the old token |
| Android 17 resizability/orientation behavior | Responsive single pane, width caps, rotation tests on phone/tablet emulators | Constrain content width; no two-pane dependency |
| CI signing secrets unavailable | Document keystore secrets, keep an offline backup, test a dry-run tag | Build and sign locally with the same keystore; upload assets manually |
| Scope creep from “full v1” | Non-goals list is explicit; phases are ordered; every feature has a success criterion | Cut polish items into post-v1; do not cut offline playback, tag safety, sync integrity or backups |

## Dependencies / ordering

- **Toolchain first:** JDK 21, Android SDK 37, NDK 28.2, Rust 1.98, Docker. The machine currently lacks a JDK on PATH; the plan installs and verifies it before Gradle work.
- **Phase order:** foundation → tags/player → library → playlists/queue → stats/recap → metadata sync/conflicts → file sync/full mirror → polish/release.
- **TagLib early:** native build is the highest-risk dependency; prove it in Phase 1 before import, tag editing or export depend on it.
- **Server before file sync:** metadata sync, auth and revisions must be stable before blob transfer and full mirror.
- **CI early:** the PR workflow lands in Phase 0 so every later task is verified continuously.
- **Release last:** signing, GHCR, screenshots and docs depend on a feature-complete app and server.
- **External:** GitHub repository/remote, GHCR, a Docker host for the documented deployment, and the home dashboard config.

## Open questions

None. Every decision is `decided` or `superseded`; there are no TBDs.
