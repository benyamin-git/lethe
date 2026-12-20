# YouTube Downloads — Design Spec

**Status:** Final
**Date:** 2026-12-20
**Mockups:** Approved 2026-12-20 (see the Download page addendum in
[`docs/mockups/decisions.md`](../../mockups/decisions.md)); shots in
`docs/mockups/shots/downloads/` (Dark only, android phone 411×891, glass on).
Two planning decisions changed details the approved mockups do not show (disabled
in-library rows and failed Active rows with Retry); per user choice the mockups stay
as approved and those additions are recorded here only.

## Objective / why

Issue #9 asks for a complete Download page that uses yt-dlp to download music from
YouTube and accepts playlist links instead of one-by-one video links. This design
adds that page to the Android app and runs yt-dlp, conversion, tagging and import
entirely on the device. Downloaded tracks become ordinary Lethe library tracks
(app-managed files, Room rows, artwork blobs) and flow into the existing optional
sync pipeline. No Lethe server is required for downloading; the server only gains a
nullable synced YouTube ID so existing libraries and previews agree across devices.

Because the app now contacts YouTube directly when the user uses this page, the
privacy wording changes from "no network call until a server is configured" to
"the app contacts YouTube only when you fetch or download; no account, cookies or
analytics are used, and nothing is sent to a Lethe server unless you configure one".

## Success criteria / definition of done

1. Library's top bar shows a Download icon beside Search; tapping pushes a
   `download` destination with a pinned back-arrow "Download" header. The five
   bottom destinations are unchanged and the standard mini player appears on the
   page when a track is playing.
2. The page implements the approved mockup states with shared theme/glass tokens
   and all copy in `res/values/strings.xml`: empty/default, fetching playlist,
   selectable playlist preview, active downloads, completed, and error. The two
   post-mockup additions are implemented: in-library rows at 38% opacity with a
   disabled checkbox, and failed Active rows with a mapped reason and Retry action.
3. The link field accepts only `https` URLs on `youtube.com`, `music.youtube.com`
   or `youtu.be`; public videos/Shorts and playlists are fetched on-device through
   yt-dlp. Non-YouTube, malformed, private, age-restricted, members-only, empty
   playlists and unavailable content show mapped error states with Retry.
4. A playlist link fetches the whole playlist flat (no arbitrary cap), shows cover,
   title, channel, available count and total duration, hides unavailable/live/
   upcoming entries with a skipped count note, and renders all rows lazily when
   "Show all N tracks" is expanded. A single video renders the same preview panel
   with one row.
5. Preview rows show title, artist (falling back to the playlist channel), duration
   and an "In library" chip for tracks matching the synced YouTube ID. Existing
   tracks are unchecked and disabled. Select all/Deselect all and the Download N
   tracks button (inside the preview panel) update with the selection; Download is
   disabled when nothing selectable is selected.
6. Downloading runs in a foreground WorkManager worker with a progress notification
   and cancel action, two concurrent track jobs maximum, persisted in Room. Leaving
   the page or app keeps it running; after process death pending work resumes and an
   in-flight track restarts from zero. Per-item cancel/cancel all/failed-row Retry
   all work.
7. Audio formats are MP3 320 kbps CBR, M4A AAC 256 kbps, Opus 160 kbps and Original
   (lossless remux/keep as M4A or Ogg/Opus); "Embed tags & cover art" (default on)
   writes fetched tags and cover art into the file with TagLib before hashing. Both
   choices persist in DataStore (first-run defaults MP3 320 + embed on) and are
   snapshotted per queued item.
8. Downloaded files land under `Downloads/<playlist>/<NN - Title>.<ext>` for
   playlists and `Downloads/<channel>/<Title>.<ext>` for single videos using the
   existing sanitization/collision rules. Metadata follows the direct yt-dlp mapping
   (title, channel, playlist/channel album, album artist, original playlist track
   number, upload year, best YouTube thumbnail as artwork). Library metadata and
   artwork are always stored even when embedding is off.
9. Tracks are imported through the existing library invariants: UUIDv5 from final
   SHA-256, artwork blob, dirty `TrackEntity` with `youtubeId`, `UploadQueue` and
   `SyncTrigger`. If a final hash matches an existing track, the YouTube ID is
   attached to that track when it has none; otherwise the job skips it with a
   duplicate message. No Lethe playlist is auto-created.
10. Recent is device-local, shows the newest 20 completed downloads with title,
    artist, artwork and relative time, supports Clear, drops entries when their
    track is deleted, and is not synced. Failed and active items never appear in
    Recent.
11. Low storage reuses `StoragePreflight`'s 256 MB safety margin: when short, the
    next item fails with a mapped "Not enough storage" reason and no further queued
    items start until Retry after space is freed; write/conversion storage failures
    map to the same reason. Transient network failures retry once automatically;
    other per-track failures leave the batch running.
12. Data model changes are complete: Room migration 5→6 adds nullable indexed
    `youtubeId` to `tracks` and the download queue/history tables; server schema v3
    adds nullable indexed `youtube_id` to `tracks`; `TrackPayload` carries optional
    `youtube_id` through pull, push, merge and conflict handling (missing field
    preserves the stored value for older clients); app archive version 3 carries
    `youtubeId`; migrations and round-trips are tested.
13. The on-device engine uses Chaquopy 17.2.0 with Python 3.13, pinned yt-dlp
    2026.12.12, yt-dlp-ejs 0.9.0, the pinned default dependency subset without
    mutagen, vendored/built quickjs-ng 0.18.0 (qjs) and the
    `dev.ffmpegkit-maintained:ffmpeg-kit-audio:8.1.7` AAR; no extractor downloads
    happen at runtime.
14. ABIs are arm64-v8a and x86_64 only (armeabi-v7a dropped); the universal release
    APK, release workflow checks, CI workflows, README, AGENTS.md, docs/release.md
    and docs/licenses.md/NOTICE are updated for the new stack and Python 3.13 build
    requirement. CI builds the Chaquopy/qjs/FFmpegKit stack without contacting
    YouTube and an offline instrumented smoke test verifies Python imports yt-dlp,
    qjs launches and FFmpegKit loads.
15. Tests cover the Download page states/actions and navigation with a fake engine
    (JVM + Compose instrumented), queue/retry/storage/cancel/options/naming/metadata
    logic, migrations (Room 5→6, server v2→v3), archive round-trip, sync payload and
    server youtube_id behavior; a manual on-device pass downloads a real video and
    playlist. No automated test or CI job contacts YouTube.
16. Scope stops at implementation, tests and docs: no version bump, signing, tag,
    GitHub release or server image publication. No telemetry, analytics or raw
    yt-dlp output in logs or UI.

## Scope

### In scope

- Android Download page, ViewModel, repository/queue, Room migration and DAOs, and
  Library top-bar entry/navigation.
- On-device engine stack: Chaquopy Python 3.13, pinned yt-dlp + EJS + dependency
  subset, vendored quickjs-ng qjs build, ffmpeg-kit-audio AAR, Python downloader
  bridge, FFmpegKit conversion, TagLib embedding, library import.
- Persisted queue and recent history, two-worker foreground execution, notification,
  cancellation, retries, mapped errors, low-storage handling, DataStore options.
- Synced nullable `youtubeId`: app Room v6, server schema v3, sync payload/pull/push/
  merge/conflict handling, app-data archive v3, migrations and tests.
- Build/CI/ABI/docs updates, licenses/NOTICE, privacy wording, tests and manual
  device verification.

### Non-goals (explicitly out)

- Server-side or companion-service yt-dlp, server download jobs, or a web UI; the
  download page is Android-only and works without a server.
- YouTube accounts, cookies, sign-in, private/members-only/paid/rented content,
  age-restricted bypass, live/upcoming recording, proxies or TLS impersonation.
- Non-YouTube sites, video downloads, subtitles/chapters, SponsorBlock, metadata
  title parsing/cleanup, custom filenames/bitrates or a format picker beyond the four
  formats and embed switch.
- In-app or automatic yt-dlp/quickjs/FFmpeg updates from the network.
- Auto-creating or editing Lethe playlists from YouTube playlists.
- Syncing download queue/history; cross-device history.
- `armeabi-v7a` (32-bit ARM) support; per-ABI APK artifacts.
- Changing the approved mockups; disabled in-library rows and failed Active rows are
  text-only spec additions.
- Version bump, signing, release, tag, GHCR image publication, or production deploy.

## Decision log

| # | Decision | Rationale | Status | Source |
| --- | --- | --- | --- | --- |
| D1 | Run a `/mockup` pass first and treat approved mockups as planning input. | User wanted to judge the page before planning. | decided | user |
| D2 | Download page lives in the Android app, pushed from a new Library top-bar Download icon beside Search; five bottom tabs unchanged. | User chose app screen and top-bar entry. | decided | user |
| D3 | Single scrolling page under a pinned back-arrow "Download" header: link field → Options → preview → Active → Recent; standard mini player shows per app rule. | Approved mockup layout plus user choice on mini player. | decided | user |
| D4 | Playlist and single-video links use a selectable preview panel with cover/title/channel/count/duration, checkbox rows, In library chips, Select all, inline Show all and Download N tracks inside the panel. | User chose selectable preview and in-panel action; mockup approved. | decided | user |
| D5 | Mockup coverage was six Download states plus a Library entry shot, Dark only, phone 411×891, glass on, one direction; neutral English copy written by planner. | User coverage choices and approval. | decided | user |
| D6 | Keep approved mockups as-is; show disabled in-library rows (38% opacity) and failed Active rows with Retry as spec-only additions. | User declined a mockup update. | decided | user |
| D7 | Planning writes and commits spec then plan under `docs/superpowers/`; no code is written in planning. | Planning skill and user file choice. | decided | user |
| D8 | yt-dlp, conversion and import run on-device; no server/companion dependency; downloads work without a configured server, then sync normally. | User chose on-device yt-dlp. | decided | user |
| D9 | Accept only https YouTube video/Playlist URLs on youtube.com, music.youtube.com and youtu.be (watch, Shorts, playlist forms); reject everything else with the invalid-link state. | User chose YouTube-only; URL forms are the standard YouTube link shapes. | decided | user |
| D10 | Public content only; no cookies/accounts; private, members-only, age-restricted or bot-challenged links show mapped errors. | User chose public links only. | decided | user |
| D11 | Live, upcoming and premiere entries are treated as unavailable (hidden from preview with skipped counter; single link shows error). | User chose hiding unavailable live content. | decided | user |
| D12 | Engine pins: Chaquopy 17.2.0, Python 3.13 runtime, yt-dlp 2026.12.12, yt-dlp-ejs 0.9.0, quickjs-ng 0.18.0, ffmpeg-kit-audio 8.1.7 (FFmpeg 8.1 line). | User asked to pin these current stable versions. | decided | user |
| D13 | Install the yt-dlp default dependency subset explicitly without mutagen (GPL-2.0-or-later): yt-dlp, yt-dlp-ejs, brotli, certifi, pycryptodomex, requests, urllib3, websockets. | User chose to keep GPL mutagen out; TagLib handles tag embedding. | decided | user |
| D14 | FFmpeg is delivered by the `dev.ffmpegkit-maintained:ffmpeg-kit-audio:8.1.7` AAR (LGPL-3.0), used for audio conversion/remux; no custom FFmpeg CLI build. | User chose the maintained AAR over a custom build. | decided | user |
| D15 | yt-dlp runs in-process through Chaquopy Python API and only selects/downloads bestaudio; FFmpegKit converts/remuxes in-process; TagLib embeds tags/cover; qjs is the external JS runtime. | Direct consequence of Chaquopy + FFmpegKit + TagLib stack. | assumed | recommendation |
| D16 | Vendor quickjs-ng 0.18.0 under `third_party/` and build qjs per ABI with a pinned script; package it as an Android executable native library. | User chose vendoring/building over prebuilt download; matches TagLib pattern. | decided | user |
| D17 | yt-dlp/EJS/quickjs stay pinned to app releases; no runtime GitHub downloads or in-app updater. | User chose deterministic updates with app releases. | decided | user |
| D18 | Support arm64-v8a and x86_64 only; drop armeabi-v7a; keep one universal APK for those ABIs and update release checks/docs/AGENTS. | User chose 64-bit ABIs for Python 3.13/16 KB pages. | decided | user |
| D19 | Downloads run in a foreground WorkManager worker with a persisted queue; they continue when leaving the page/app; an in-flight track restarts from zero after process death (no partial resume). | User chose foreground worker + persisted queue. | decided | user |
| D20 | Limit to two concurrent track jobs; the rest stay queued. | User chose two at once to match the Active mockup. | decided | user |
| D21 | Downloads use any available network (Wi-Fi, mobile, roaming); existing Sync network policy remains for sync transfers only. | User chose user-started any-network behaviour. | decided | user |
| D22 | Persist format and embed-switch choices in DataStore; first-run defaults are MP3 320 kbps and embed on. | User chose remembering last options. | decided | user |
| D23 | Exact formats: MP3 320 kbps CBR, M4A AAC 256 kbps, Opus 160 kbps, Original lossless remux/keep (M4A/AAC or Ogg/Opus). | User chose the 320/AAC256/Opus160 tier. | decided | user |
| D24 | Folder layout: playlists `Downloads/<playlist>/<NN - Title>.<ext>`, singles `Downloads/<channel>/<Title>.<ext>`, using LibraryPaths sanitization and collision suffixes. | User chose playlist/channel subfolders. | decided | user |
| D25 | File prefix NN and trackNo use the original YouTube playlist position even when only a subset is downloaded. | User chose original playlist position. | decided | user |
| D26 | Direct yt-dlp tag mapping: title=video title, artist=channel/uploader, album=playlist title or channel, albumArtist=channel, trackNo=playlist position, year=upload year, artwork=best thumbnail; no title parsing; genre/composer/comment empty. | User chose direct fields. | decided | user |
| D27 | Library DB and artwork store always receive the fetched metadata; the embed switch only controls whether tags+cover are also written into the audio file via TagLib before hashing/import. | User chose library metadata always + switch embeds in file. | decided | user |
| D28 | Preview flat-fetches the whole playlist lazily with no cap; unavailable/live/upcoming entries are omitted with a skipped count note; if none remain, show error. | User chose all entries and hide+note. | decided | user |
| D29 | Select all selects every selectable (non-in-library) track and toggles to Deselect all; Download is disabled with zero selected. | Standard selection behaviour consistent with the mockup. | assumed | recommendation |
| D30 | Tracks matched by synced YouTube ID are unchecked and disabled at 38% opacity with an In library chip. | User chose unchecked+disabled and kept mockups unchanged. | decided | user |
| D31 | Add a synced nullable YouTube source ID to tracks in app Room (v6), server (schema v3) and `TrackPayload`. | User chose synced YouTube ID. | decided | user |
| D32 | Name the field `youtubeId` / `youtube_id`; keep it hidden metadata (not in Tag editor). | User chose the specific name and hidden UI. | decided | user |
| D33 | On sync, a missing `youtube_id` field in an older client payload preserves the server's stored value; only a present value updates/attaches it; track conflicts do not expose it as an editable field. | Backward compatibility with older clients and uneditable metadata. | assumed | recommendation |
| D34 | If a finished file hash matches an existing track: attach the YouTube ID when absent (dirty/sync) and mark the job completed as already present, deleting temp; if it has another ID, skip with a duplicate message. | User chose linking to the existing track. | decided | user |
| D35 | Track failures do not stop the batch; failed rows show a reason + Retry; transient network errors auto-retry once; raw yt-dlp output is never shown or logged. | User chose batch continuation with auto-retry; privacy rule. | decided | user |
| D36 | Error messages are mapped per category (offline, not a YouTube link, private/age/unavailable, empty/all-unavailable playlist, all selected already in library, extraction failure, conversion/storage failure). | User chose mapped failure messages. | decided | user |
| D37 | Recent is device-local, newest 20 completed entries with title/artist snapshot, artwork and time; Clear removes all; deleting a track removes its entries; not synced. | User chose local last 20. | decided | user |
| D38 | Do not auto-create or edit a Lethe playlist from a YouTube playlist download. | User chose no auto-created playlist. | decided | user |
| D39 | Reuse `StoragePreflight`'s 256 MB margin before each track: when short, fail that item with "Not enough storage" and stop starting queued items until Retry; write errors map to the same reason. | User chose pause with storage error. | decided | user |
| D40 | Queue/history live in new Room tables added in migration 5→6 (status, progress, option snapshot, error, timestamps); completed rows beyond 20 are pruned. | User chose Room tables + persisted queue. | decided | user |
| D41 | Tests: fake engine for JVM + Compose tests; CI builds the stack and runs an offline Python/qjs/FFmpegKit smoke check; real YouTube fetch/download is a manual on-device step; no live YouTube CI. | User chose the offline testing strategy. | decided | user |
| D42 | Stop the plan at implementation, tests and docs; no version bump/signing/release/server image publication. | User chose the scope boundary. | decided | user |
| D43 | Verification uses the public-repo GitHub Actions CI gate plus the nightly/approved-emulator instrumented route and a manual device pass; no heavy local builds by default. | Matches repository offload policy. | assumed | recommendation |
| D44 | App-data archive bumps to version 3 and `ArchiveTrack` gains optional `youtubeId`; download queue/history are device-local and excluded from backups. | Preserve synced source metadata in portable archives without device-local state. | assumed | recommendation |
| D45 | One foreground notification on a dedicated downloads channel shows active/queued counts and progress; its Cancel action equals Cancel all (cancel active+queued, keep completed/Recent); per-item cancel stops/removes only that item and the queue continues. | Mirrors existing sync/transfer notification behaviour and the page actions. | assumed | recommendation |
| D46 | Each queued item snapshots its format/embed options at enqueue; Retry uses that snapshot; new downloads use current saved options. | Keeps queued work deterministic if options change. | assumed | recommendation |
| D47 | Progress comes from yt-dlp hooks and FFmpegKit statistics; percentages are clamped and ETA text appears only when known. | Matches mockup Active summary and avoids invented estimates. | assumed | recommendation |
| D48 | Single-video watch/shorts links download that video only (even if a `list` param is present); playlist URLs fetch the playlist. | Predictable single-video vs playlist intent. | assumed | recommendation |
| D49 | URL parsing requires https, allowed YouTube hosts and recognizable video/playlist IDs; normalized IDs are stored as youtubeId. | Security and stable duplicate matching. | assumed | recommendation |
| D50 | Flat-playlist entries without per-entry artist use the playlist channel/owner as fallback; unknown durations show `--:--` and store 0 until download fills real values. | Flat metadata is incomplete for some playlists. | assumed | recommendation |
| D51 | No new Android permissions: reuse INTERNET, foreground data-sync service and notification permission flows. | Existing manifest already covers the feature. | assumed | recommendation |
| D52 | `Original` falls back to Opus 160 conversion only if the source is neither AAC nor Opus (cannot be losslessly remuxed into a supported type). | Keeps Original useful without unsupported containers. | assumed | recommendation |
| D53 | Follow existing app conventions: strings only in `strings.xml`, house glass/chrome components, Hilt/MVVM/repositories, no analytics and no raw output logs; docs/privacy wording updated for direct YouTube access. | Repo rules and approved design system. | decided | user |
| D54 | The Options panel starts collapsed and toggles when its header row is tapped; the preview mockup shows it expanded only to expose the controls. | Keeps the preview visible while the collapsed summary still states the active format and embed state. | assumed | recommendation |
| D55 | Each enqueue is one batch (`batchId`, `batchTotal`); Active totals count the whole batch, and when no active/queued/failed items remain the latest completed batch shows the Downloaded summary panel until a new batch starts or Recent is cleared. | Matches the approved Active and Completed mockup states without a separate job system. | assumed | recommendation |

## Architecture

### 1. Shell, navigation and Download screen

- `navigation/Destinations.kt` gains `Destination.Download` (`route = "download"`);
  `LetheNavHost` registers the route; `LibraryScreen` adds an icon-only Download
  action (reusing `ic_download`, content description "Download") before the Search
  icon in its top bar. `LetheScaffold`'s mini-player rule is unchanged, so the
  ordinary mini player shows on the pushed page when a track plays.
- `ui/download/DownloadScreen.kt` + `DownloadViewModel.kt` render the approved
  mockup under `ChromeScreen` (pinned back arrow + `headlineMedium` "Download"),
  using `LazyColumn` content with `topInset` padding and the existing glass/theme
  tokens. States: empty/default, fetching, preview, active/completed/error, plus
  failed Active rows and disabled in-library rows per D6/D30/D35.
- `DownloadUiState` (immutable) contains the link text, fetch state
  (`Idle`/`Fetching`/`Loaded`/`Error`), preview (`DownloadPreview`: playlist info,
  entries with `youtubeId`, title, artist, duration, original index, availability/
  in-library flags, skipped count), options (format enum + embed flag), active items
  (`DownloadItemUi` with status/progress/error), computed selected count and Recent
  items (latest 20 with relative time). `DownloadActions` carries input/selection/
  fetch/download/cancel/retry/clear/options callbacks; all copy comes from
  `strings.xml` (new `download_*` keys).
- Preview behavior: `Fetch` validates and calls the preview engine; `Select all`
  toggles all selectable entries; `Download N tracks` enqueues selected entries and
  clears the preview/link; preview rows for in-library IDs are unchecked/disabled;
  `Show all` expands the lazy list inline; unavailable entries are omitted and
  counted in the summary; a single video renders one row in the same panel.
- Active rows show queued, downloading/converting with percentage and progress bar,
  failed with mapped reason + Retry, and trailing cancel/remove buttons. The Active
  summary counts the whole batch from its `batchId`/`batchTotal`; once no active/
  queued/failed items remain, the latest completed batch renders the accent Downloaded
  summary panel until a new batch starts or Recent is cleared. Recent rows show
  artwork/title/artist/time and a Clear action in the section head. The Options panel
  starts collapsed and toggles on tap.

### 2. Data model and persistence

- Room migration 5→6 (`Migrations.kt`, schemas regenerated):
  - `tracks` gains nullable `youtubeId TEXT` with an index.
  - New `download_items` table for the persisted queue/history (id, batchId,
    batchTotal, youtubeId, sourceUrl, kind, title, artist, channel, playlistTitle,
    playlistIndex, durationMs, thumbnailUrl, format, embedTags, status, progress,
    etaSeconds, errorKind, trackId, blobHash, artworkHash, createdAt, startedAt,
    completedAt, updatedAt). Statuses: Queued, Downloading, Converting, Importing,
    Completed, Failed. Completed rows form Recent ordered by completedAt; older rows
    beyond 20 are pruned; Clear deletes completed rows; track deletion removes
    matching entries. Batch counts are queried per `batchId` for the Active summary
    and the completed summary panel.
- `DownloadDao`/`DownloadRepository` own enqueue, state transitions, queue
  queries, history pruning and bulk cancel/retry. `DownloadOptionsRepository`
  (DataStore in `SettingsRepository`) persists format + embed flag with defaults.
- Process-death recovery: at worker start, rows left in Downloading/Converting/
  Importing are reset to Queued and the working directory is emptied; the
  interrupted track restarts from its source.
- `TrackEntity`/domain mappings, `MutationBuilder`, `SyncApply`, conflict/merge and
  merge-manager paths preserve `youtubeId`; existing SAF imports leave it null.
- App-data archive version 3 adds optional `youtubeId` to `ArchiveTrack` and its
  export/restore mappings (accepts versions 1..3); queue/history are not archived.

### 3. Sync and server

- Server migration `0003_youtube_id.sql` adds nullable `youtube_id` to `tracks`
  with an index and bumps `SCHEMA_VERSION` to 3 (`server/src/db.rs`).
- `TrackPayload` gains optional `youtube_id`; pull selects it, upserts/merges write
  it, and a missing field from older clients preserves the existing column value
  (D33). Validation stays compatible; no conflict field is added.
- App `TrackPayload` serializes `youtube_id`; `applyRemoteTrack` and
  `toTrackEntity` copy it; archive/backup and merge flows keep it.
- Existing server status/health/API shapes remain otherwise unchanged; docs record
  schema 3 and the forward-only upgrade note.

### 4. On-device engine stack

- Chaquopy 17.2.0 adds Python 3.13 to the app module (`com.chaquo.python` plugin,
  `chaquopy` block pinning the dependency subset from D13) with Python sources in
  `app/src/main/python/`; build machines need Python 3.13 (CI `setup-python`,
  README/docs/release updates).
- `quickjs-ng` v0.18.0 is vendored under `third_party/quickjs-ng/` with its license;
  a pinned build task/script compiles `qjs` for arm64-v8a and x86_64 with 16 KB page
  alignment and packages it as a native executable library that the app runs from
  the native library directory. yt-dlp receives `--js-runtimes quickjs:<path>`.
- `ffmpeg-kit-audio:8.1.7` supplies FFmpeg 8.1 audio conversion/remux in-process;
  its LGPL-3.0 notices/source links and quickjs-ng, Python, yt-dlp and dependency
  notices are added to `NOTICE` and `docs/licenses.md`.
- Kotlin engine interfaces keep Android/sync code testable: a preview interface
  and a per-track download interface backed by Chaquopy Python
  (`lethe_downloader.py`) and FFmpegKit; Python returns structured preview JSON and
  reports download progress/cancellation through hooks; FFmpegKit converts/remuxes;
  TagLib writes tags/cover when embedding is on.
- Python preview extraction uses yt-dlp flat playlist extraction with unavailable/
  live filtering and metadata normalization; single-video extraction uses full
  info. A local single retry handles transient network errors per D35.

### 5. Download, conversion and import pipeline

1. Validate and parse the link; fetch preview; detect in-library IDs from Room.
2. Enqueue selected entries as `download_items` with an options snapshot; start
   or join the unique foreground `DownloadWorker`.
3. Worker runs up to two item pipelines concurrently:
   - Storage preflight (`StoragePreflight.assess(0)`); when short, fail one item
     with the storage reason and stop starting further items.
   - yt-dlp Python downloads `bestaudio` to a private working directory with
     progress/cancel hooks (no yt-dlp postprocessors).
   - FFmpegKit converts/remuxes according to the format (D23/D52) to the final
     extension; FFmpegKit session statistics feed conversion progress.
   - Metadata from preview/info is normalized (D26). Best thumbnail bytes are
     stored through `ArtworkRepository`; when embedding is on, tags + artwork are
     written to the file with the existing TagLib writer before the final hash.
   - The final file is hashed (SHA-256), dedupe rules from D34 applied, then moved
     under `Downloads/<playlist-or-channel>/...` (collision-safe relative path) and
     a dirty `TrackEntity` with `youtubeId`, UUIDv5 from the final hash, artwork
     and metadata is upserted. `UploadQueue.enqueue(track.id)`, `SyncTrigger`, and
     `FolderIndexer.rebuild()` run; the item becomes Completed and enters Recent.
   - Temporary files are always removed on success, cancel and failure.
4. `Retry` resets a failed item to Queued with its stored snapshot and re-enqueues
   the worker; `Cancel all` cancels the worker and removes active/queued rows;
   per-item cancel removes queued rows or stops an active pipeline and lets the
   queue continue.
5. The foreground notification is refreshed from item progress (batch counts +
   overall percentage) on a dedicated downloads channel, with a Cancel action.

### 6. Errors, storage and privacy

- Mapped `DownloadError` kinds drive the Fetch error panel, per-track failed row
  and UI copy (D36); raw yt-dlp stderr is neither displayed nor logged.
- The preview error state keeps the URL in the field and offers Try again; per-track
  failure rows offer Retry; storage failures stop starting new items until retried.
- Only YouTube hosts are fetched; no cookies/accounts/telemetry; debug logs exclude
  URLs/request bodies/yt-dlp output. Privacy wording is updated across README,
  AGENTS.md and docs/architecture.md.

### 7. Build, CI and docs

- `gradle/libs.versions.toml`/`app/build.gradle.kts`: Chaquopy plugin + Python
  dependencies, ffmpeg-kit-audio AAR, generated quickjs native lib, ABI filters
  arm64-v8a + x86_64, legacy native packaging/extraction for qjs as needed.
- `third_party/quickjs-ng/` + build script/task, Python module
  `app/src/main/python/lethe_downloader.py`, Kotlin engine bridge, worker,
  repository/DAO/entities, UI/ViewModel, strings/drawable reuse, navigation.
- Workflows: CI adds Python 3.13 setup for Android jobs and a Python/qjs/FFmpegKit
  offline smoke check; release workflow checks the two ABIs and updated
  artifact description; `scripts/ci-android.sh` remains the Gradle entry; release
  docs list Python 3.13/NDK requirements.
- Docs updated: README (features, requirements, install/ABI note, privacy), AGENTS
  (layout/conventions, 64-bit ABIs, download rules, privacy wording), architecture
  (new pipeline), server.md (schema 3 note), release.md, licenses.md and NOTICE.

## Risks + rollback

| Risk | Mitigation / rollback |
| --- | --- |
| Chaquopy / yt-dlp dependency wheels unavailable or build breaks on AGP 9.5/CI. | Early de-risk task builds the Python stack in a minimal Gradle/CI step; pin versions; isolate the engine behind interfaces so UI/queue tasks still build; fall back to pure-Python package pins where a native wheel is missing. |
| YouTube extraction requires JS runtime/EJS changes after app release. | Pinned quickjs-ng + yt-dlp-ejs installed as packages with `--js-runtimes quickjs`; offline smoke test exercises import/qjs launch; documented update process via app release; mapped extractor error. |
| APK size grows sharply and 64-bit ABI drop affects users. | Python/FFmpeg/qjs sizes measured in CI; drop armeabi-v7a explicitly in docs/release notes; keep universal APK for arm64/x86_64; no duplicate ABI slices. |
| FFmpegKit/qjs licensing or 16 KB page alignment issues. | LGPL notices/source links in NOTICE/licenses; quickjs-ng built with max-page-size=16384; FFmpegKit AAR is 16 KB aligned; build/test on x86_64 emulator and arm64 device. |
| Process death or corrupt queue leaves stuck items/files. | Worker start resets in-flight states and clears working dir; temp files cleaned in finally; DAO tests cover transitions/pruning; cancel/retry paths tested. |
| Sync youtube_id breaks older clients or fills conflicts. | Optional payload field; absent field preserves server value; youtube_id excluded from editable conflict fields; server + app migration tests; schema forward-only documented. |
| Rescan or backup overwrites/loses source IDs. | Rescan preserves existing rows by path/hash; archive v3 round-trips youtubeId; tests cover rescan, archive restore and merge/delete paths. |

Rollback: revert the feature commits; Room/server migrations are forward-only, so
rolling back an upgraded install requires clearing app data/restoring a server
backup as with previous schema bumps. Existing SAF imports/sync are unaffected when
the page is unused.

## Dependencies / ordering

1. Engine de-risk: Chaquopy/Python dependency build, quickjs-ng build, FFmpegKit
   wiring and offline smoke before UI/queue work depends on it.
2. Data model migrations and sync field (Room v6, server v3, TrackPayload/archive)
   before UI/preview matching and worker import.
3. Engine bridge + preview parsing before Download screen states.
4. Queue/worker/import pipeline before Recent/notifications/cancel/retry and
   low-storage handling.
5. UI/navigation and strings once engine/queue interfaces exist; tests travel with
   each task; docs/CI/release changes and manual device pass last.

## Open questions

None. Every decision is `decided` or explicitly flagged `assumed` (D15, D29, D33,
D43, D44, D45, D46, D47, D48, D49, D50, D51, D52, D54, D55).
