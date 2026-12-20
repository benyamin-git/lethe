# YouTube Downloads — Implementation Plan

**Spec:** [2026-12-20-youtube-downloads-design.md](../specs/2026-12-20-youtube-downloads-design.md)
**Date:** 2026-12-20
**Status:** Ready to execute
**Mockups:** Approved 2026-12-20; addendum in [`docs/mockups/decisions.md`](../../mockups/decisions.md)
and shots in [`docs/mockups/shots/downloads/`](../../mockups/shots/downloads/).
The approved mockups are not regenerated. Disabled in-library rows (38% opacity) and
failed Active rows with Retry are spec-only additions.

## How to use this plan

- One task = one logical commit. Do not squash tasks; do not start a task before the
  previous task's verification is green.
- Android compilation and tests are offloaded. Use the public repository's GitHub
  Actions `CI` workflow (`scripts/ci-android.sh`, `scripts/ci-server.sh`) and
  `nightly.yml` for instrumented tests. Only run Gradle locally with the user's
  explicit approval, one heavy build at a time, with `ANDROID_SERIAL=emulator-5554`
  when an emulator is approved and running. Never start an emulator without approval.
- The repository is public; Actions minutes are free. Still never call work verified
  until the relevant `ci.yml` and `nightly.yml` runs are green.
- No version bump, signing change, tag, GitHub release or server image publication.
- Keep every user-visible string in `app/src/main/res/values/strings.xml`; never
  hard-code English in composables.
- No analytics, telemetry or crash SDK. Never log tokens, Authorization headers,
  request bodies, YouTube URLs or raw yt-dlp/FFmpeg output.

## Global constraints

- App ID `dev.benyamin.lethe`; route `download`; Room schema bumps 5→6; server schema
  bumps 2→3; app-data archive bumps 2→3.
- Pins: Chaquopy `17.2.0`, Python runtime `3.13`, `yt-dlp==2026.12.12`,
  `yt-dlp-ejs==0.9.0`, `brotli==1.2.1`, `certifi==2026.11.20`,
  `pycryptodomex==3.24.2`, `requests==2.34.2`, `urllib3==2.8.1`,
  `websockets==17.4`; no `mutagen`; `quickjs-ng` `v0.18.0` vendored/built;
  `dev.ffmpegkit-maintained:ffmpeg-kit-audio:8.1.7`.
- ABIs: `arm64-v8a` and `x86_64` only; drop `armeabi-v7a` from Gradle filters,
  release checks, docs and AGENTS.md.
- Formats: MP3 320 kbps CBR (`libmp3lame`), M4A AAC 256 kbps (`aac`), Opus 160 kbps
  (`libopus`), Original = lossless remux/keep (AAC→`.m4a`, Opus→`.opus`, otherwise
  Opus 160 fallback). Extensions only `mp3`, `m4a`, `opus`.
- Options defaults: `Mp3` + `embedTags = true`; DataStore keys `download_format`
  (wire names `mp3`, `m4a`, `opus`, `original`) and `download_embed_tags`.
- Metadata: title = video title; artist = channel/uploader (fallback playlist
  channel); album = playlist title or channel; albumArtist = channel; trackNo =
  original playlist position; year = upload year; genre/composer/comment empty; best
  thumbnail as artwork (JPEG/PNG); no title parsing.
- Library paths: `Downloads/<sanitized playlist or channel>/<%02d - sanitized title>.<ext>`
  for playlists; `Downloads/<sanitized channel>/<sanitized title>.<ext>` for single
  videos; LibraryPaths sanitization (120-char segment cap) and existing hash-suffix
  collision handling.
- Queue: Room-persisted; foreground WorkManager worker with `NetworkType.CONNECTED`;
  max 2 concurrent pipelines; batch id per enqueue; in-flight resets to Queued and
  working directory clears on start; 2-second delay before a single automatic retry
  for transient network errors; completed history is newest 20 (pruned on completion);
  no partial resume; low storage via `StoragePreflight` 256 MB margin stops starting
  new items and marks the next item Failed(Storage).
- Writing order in the pipeline: art → embed tags/cover via TagLib (if enabled) →
  SHA-256 → dedupe/link → move into library → TrackEntity/Room/UploadQueue/SyncTrigger.
- No server dependency for downloads; server only gains nullable `youtube_id` on
  tracks/payload/merge/pull with absent-field-means-preserve semantics.
- Glass/theme rules from AGENTS.md: `ChromeScreen`, `glassSub` grouped panels,
  `glassPanel` preview/loading panels, `accentPanel()` for Active/completed summary,
  primary fills for selected controls, no raw hex in composables, all strings in
  `strings.xml`, hidden YouTube ID in Tag editor.
- No new dependencies other than the engine stack above; no mockup regeneration; no
  version bump/release; no live YouTube calls in automated tests or CI.

## Phase 1 — Engine de-risk and data foundations

### Task 1.1 — Add the pinned on-device engine stack (Chaquopy, FFmpegKit, QuickJS, 64-bit ABIs)

**Files**
- `gradle/libs.versions.toml`
- `build.gradle.kts`
- `app/build.gradle.kts`
- `third_party/quickjs-ng/` (vendored quickjs-ng v0.18.0 source + `LICENSE`)
- `scripts/build-quickjs-android.sh` (new)
- `app/src/main/python/lethe_downloader.py` (new, minimal)
- `.github/workflows/ci.yml`, `.github/workflows/nightly.yml`, `.github/workflows/release.yml`
- `app/src/androidTest/java/dev/benyamin/lethe/download/DownloadEngineSmokeTest.kt` (new)

**Interfaces**
- Version catalog additions:
  ```toml
  [versions]
  chaquopy = "17.2.0"
  ffmpegKit = "8.1.7"

  [libraries]
  ffmpeg-kit-audio = { group = "dev.ffmpegkit-maintained", name = "ffmpeg-kit-audio", version.ref = "ffmpegKit" }

  [plugins]
  chaquopy = { id = "com.chaquo.python", version.ref = "chaquopy" }
  ```
  Root `build.gradle.kts` declares `alias(libs.plugins.chaquopy) apply false`.
- `app/build.gradle.kts`: apply `chaquopy`; `ndk.abiFilters += listOf("arm64-v8a", "x86_64")`;
  dependency `implementation(libs.ffmpeg.kit.audio)`; Chaquopy block:
  ```kotlin
  chaquopy {
      defaultConfig {
          version = "3.13"
          pip {
              install("yt-dlp==2026.12.12")
              install("yt-dlp-ejs==0.9.0")
              install("brotli==1.2.1")
              install("certifi==2026.11.20")
              install("pycryptodomex==3.24.2")
              install("requests==2.34.2")
              install("urllib3==2.8.1")
              install("websockets==17.4")
          }
      }
  }
  ```
  Register `buildQuickJs` (an `Exec` task running `bash scripts/build-quickjs-android.sh`
  with `android.ndkDirectory` and `layout.buildDirectory.dir("generated/quickjs")`),
  add the generated directory to `sourceSets["main"].jniLibs`, make `preBuild` depend
  on it, and set `packaging.jniLibs { useLegacyPackaging = true; keepDebugSymbols += "**/libqjs.so" }`.
- `scripts/build-quickjs-android.sh <ndk-dir> <out-dir>`: configure/build quickjs-ng
  with the NDK CMake toolchain for `arm64-v8a` and `x86_64`, `-DANDROID_PLATFORM=android-29`,
  `-DCMAKE_EXE_LINKER_FLAGS="-Wl,-z,max-page-size=16384"`, and copy each resulting
  `qjs` executable to `<out-dir>/<abi>/libqjs.so`.
- `lethe_downloader.py` initial module:
  ```python
  import importlib.metadata
  import json
  import platform
  import yt_dlp

  def runtime_versions() -> str:
      return json.dumps({
          "yt_dlp": yt_dlp.version.__version__,
          "yt_dlp_ejs": importlib.metadata.version("yt-dlp-ejs"),
          "python": platform.python_version(),
      })
  ```
  Returns JSON `{"yt_dlp": "2026.12.12", "yt_dlp_ejs": "0.9.0", "python": "<major.minor>"}`
  using `yt_dlp.version.__version__` and `importlib.metadata.version("yt-dlp-ejs")`.
- CI/nightly/release workflows add `actions/setup-python@v5` with
  `python-version: "3.13"` to Android jobs before Gradle. Release workflow changes
  the ABI list to `arm64-v8a x86_64` and checks `lib/%s/libqjs.so` alongside
  `libtaglib_jni.so` for those two ABIs.
- `DownloadEngineSmokeTest` (no network):
  - `Python.getInstance().getModule("lethe_downloader").callAttr("runtime_versions")`
    parses and reports `yt_dlp == "2026.12.12"`, `yt_dlp_ejs == "0.9.0"`;
  - imports `brotli`, `certifi`, `Cryptodome`, `requests`, `urllib3`, `websockets`
    from Python without ImportError;
  - executes `File(nativeLibraryDir, "libqjs.so") -e "print(1+1)"` and asserts stdout
    `2`;
  - executes `FFmpegKit.execute("-version")` and asserts success return code.

**Steps**
1. Vendor quickjs-ng v0.18.0 source and license; write the build script and test it
   through Gradle's generated jniLibs wiring in CI.
2. Add Chaquopy plugin and Python pins; verify the wheels resolve/build on CI (public
   repo) before starting any UI work.
3. Add FFmpegKit audio dependency and smoke test; add Python 3.13 setup to every
   Android workflow job.
4. Update release ABI verification and remove armeabi-v7a from the build filters.

**Verification**
- GitHub Actions `CI` → `Android` job runs `bash scripts/ci-android.sh` →
  `BUILD SUCCESSFUL` (lint, JVM tests, debug APK, androidTest APK compile) and the
  Release workflow's ABI check list no longer contains `armeabi-v7a`.
- `nightly.yml` dispatch (or an approved local run with
  `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.benyamin.lethe.download.DownloadEngineSmokeTest`)
  → `DownloadEngineSmokeTest` passes all four checks.

**Commit**
`build(android): add on-device yt-dlp engine stack`

### Task 1.2 — Add Room v6 schema (`youtubeId`, download queue/history) and download options

**Files**
- `app/src/main/java/dev/benyamin/lethe/data/download/DownloadModels.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/data/db/entity/TrackEntity.kt`
- `app/src/main/java/dev/benyamin/lethe/data/db/entity/DownloadItemEntity.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/data/db/dao/TrackDao.kt`
- `app/src/main/java/dev/benyamin/lethe/data/db/dao/DownloadDao.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/data/db/LetheDatabase.kt`
- `app/src/main/java/dev/benyamin/lethe/data/db/Migrations.kt`
- `app/src/main/java/dev/benyamin/lethe/data/db/DatabaseModule.kt`
- `app/src/main/java/dev/benyamin/lethe/data/settings/SettingsRepository.kt`
- `app/schemas/dev.benyamin.lethe.data.db.LetheDatabase/6.json` (generated)
- `app/src/androidTest/java/dev/benyamin/lethe/db/MigrationTest.kt`
- `app/src/test/java/dev/benyamin/lethe/data/settings/SettingsRepositoryTest.kt`
- `app/src/test/java/dev/benyamin/lethe/data/TestDaos.kt`

**Interfaces**
- `DownloadModels.kt`:
  ```kotlin
  enum class DownloadFormat(val wireName: String) { Mp3("mp3"), M4a("m4a"), Opus("opus"), Original("original") }
  data class DownloadOptions(val format: DownloadFormat = DownloadFormat.Mp3, val embedTags: Boolean = true)
  enum class DownloadItemStatus(val wireName: String) { Queued, Downloading, Converting, Importing, Completed, Failed }
  enum class DownloadErrorKind(val wireName: String) {
      Offline, InvalidLink, Unavailable, EmptyPlaylist, AllInLibrary,
      Extraction, Conversion, Storage, Duplicate, Unknown,
  }
  enum class PreviewKind(val wireName: String) { Video("video"), Playlist("playlist") }
  class DownloadFailureException(val kind: DownloadErrorKind, cause: Throwable? = null) : Exception(kind.wireName, cause)
  ```
- `TrackEntity` adds `val youtubeId: String? = null`.
- `DownloadItemEntity`:
  ```kotlin
  @Entity(
      tableName = "download_items",
      indices = [Index("status"), Index("completedAt"), Index("youtubeId"), Index("batchId")],
  )
  data class DownloadItemEntity(
      @PrimaryKey val id: String,
      val batchId: String,
      val batchTotal: Int,
      val youtubeId: String,
      val sourceUrl: String,
      val kind: String,
      val title: String,
      val artist: String,
      val channel: String,
      val playlistTitle: String?,
      val playlistIndex: Int?,
      val durationMs: Long,
      val thumbnailUrl: String?,
      val format: String,
      val embedTags: Boolean,
      val status: String,
      val progress: Int = 0,
      val etaSeconds: Long? = null,
      val errorKind: String? = null,
      val trackId: String? = null,
      val blobHash: String? = null,
      val artworkHash: String? = null,
      val createdAt: Long,
      val startedAt: Long? = null,
      val completedAt: Long? = null,
      val updatedAt: Long,
  )
  ```
- `DownloadDao`:
  ```kotlin
  @Query("SELECT * FROM download_items WHERE status IN ('Queued','Downloading','Converting','Importing','Failed') ORDER BY createdAt ASC, id ASC")
  fun observeActive(): Flow<List<DownloadItemEntity>>
  @Query("SELECT * FROM download_items WHERE status = 'Completed' ORDER BY completedAt DESC LIMIT :limit")
  fun observeRecent(limit: Int = 20): Flow<List<DownloadItemEntity>>
  @Query("SELECT * FROM download_items WHERE batchId = :batchId")
  fun observeBatchItems(batchId: String): Flow<List<DownloadItemEntity>>
  suspend fun getById(id: String): DownloadItemEntity?
  @Query("SELECT * FROM download_items WHERE status = 'Queued' ORDER BY createdAt ASC, id ASC LIMIT 1")
  suspend fun getNextQueued(): DownloadItemEntity?
  suspend fun insertAll(items: List<DownloadItemEntity>)
  suspend fun upsert(item: DownloadItemEntity)
  @Query("DELETE FROM download_items WHERE id = :id") suspend fun deleteById(id: String)
  @Query("DELETE FROM download_items WHERE id IN (:ids)") suspend fun deleteByIds(ids: List<String>)
  @Query("DELETE FROM download_items WHERE status = 'Completed'") suspend fun deleteCompleted()
  @Query("DELETE FROM download_items WHERE trackId IN (:trackIds)") suspend fun deleteByTrackIds(trackIds: List<String>)
  @Query("DELETE FROM download_items WHERE id IN (SELECT id FROM download_items WHERE status = 'Completed' ORDER BY completedAt DESC LIMIT -1 OFFSET :keep)")
  suspend fun pruneCompleted(keep: Int = 20)
  @Query("DELETE FROM download_items WHERE status != 'Completed'") suspend fun deleteActive()
  @Query("UPDATE download_items SET status = 'Queued', progress = 0, etaSeconds = NULL, errorKind = NULL, startedAt = NULL, updatedAt = :now WHERE status IN ('Downloading','Converting','Importing')")
  suspend fun resetInFlight(now: Long)
  ```
- `TrackDao` additions:
  ```kotlin
  @Query("SELECT youtubeId FROM tracks WHERE deletedAt IS NULL AND youtubeId IS NOT NULL")
  suspend fun getLiveYouTubeIds(): List<String>
  @Query("SELECT * FROM tracks WHERE youtubeId = :youtubeId AND deletedAt IS NULL LIMIT 1")
  suspend fun getLiveByYouTubeId(youtubeId: String): TrackEntity?
  ```
- `LetheDatabase`: version 6, add `DownloadItemEntity`, `abstract fun downloadDao(): DownloadDao`.
- `Migrations.kt` `MIGRATION_5_6`: `ALTER TABLE tracks ADD COLUMN youtubeId TEXT`; create
  `index_tracks_youtubeId`; create `download_items` with the fields above; indexes
  `index_download_items_status`, `index_download_items_completedAt`,
  `index_download_items_youtubeId`, `index_download_items_batchId`.
- `DatabaseModule` registers migration 5→6 and provides `DownloadDao`.
- `SettingsRepository`: `val downloadOptions: Flow<DownloadOptions>` and
  `suspend fun setDownloadOptions(options: DownloadOptions)` using preference keys
  `download_format` (`wireName`) and `download_embed_tags` (default true); unknown
  format values fall back to `Mp3`.
- Update `TestDaos.kt`'s `FakeTrackDao` and add a fake `DownloadDao` for later unit
  tests (in-memory flows/lists).

**Steps**
1. Add models/entity/DAO and migration; update database version and module wiring.
2. Update SettingsRepository and tests.
3. Regenerate Room schema 6 (via CI `:app:assembleDebug`/schema export; commit the
   generated `6.json`); extend `MigrationTest` with a 5→6 test verifying existing
   tracks/playlists/events survive, `youtubeId` is null, and `download_items` exists
   with its indexes.

**Verification**
- GitHub Actions `CI` → `bash scripts/ci-android.sh` → `BUILD SUCCESSFUL`.
- Instrumented `MigrationTest` + `SettingsRepositoryTest` on nightly/approved
  emulator → pass (5→6 migration preserves rows, defaults `Mp3`/embed true).

**Commit**
`feat(data): add youtubeId and download queue schema (Room v6)`

### Task 1.3 — Server schema v3 and nullable `youtube_id` sync

**Files**
- `server/migrations/0003_youtube_id.sql` (new)
- `server/src/db.rs`
- `server/src/models/sync.rs`
- `server/src/sync.rs`
- `server/tests/sync.rs`
- `server/tests/*` (only assertions hard-coding schema version 2, if any)

**Interfaces**
- `0003_youtube_id.sql`:
  ```sql
  ALTER TABLE tracks ADD COLUMN youtube_id TEXT;
  CREATE INDEX idx_tracks_youtube_id ON tracks (youtube_id);
  UPDATE meta SET value = '3' WHERE key = 'schema_version';
  ```
- `db::SCHEMA_VERSION = 3`.
- `TrackPayload` gains:
  ```rust
  #[serde(default, skip_serializing_if = "Option::is_none")]
  pub youtube_id: Option<String>,
  ```
  Missing/null is `None`; `None` on update/merge preserves the stored column value
  (`COALESCE(?, youtube_id)`), new inserts store null. Pull and merge payloads include
  the stored value when present.
- `TRACK_SELECT` includes `youtube_id`; `TrackRow`/payload conversion copies it;
  `insert_track` includes the column; `upsert_track` and `merge_track` update it with
  `COALESCE(?, youtube_id)`; validation allows `None` or a non-empty trimmed value of
  1..64 ASCII `[A-Za-z0-9_-]` characters.
- Server tests in `server/tests/sync.rs`:
  - upsert with `youtube_id` appears on pull;
  - an older payload omitting `youtube_id` updates other fields and preserves the
    stored `youtube_id`;
  - merge carries/preserves `youtube_id`;
  - blank/overlong/invalid characters return a mutation error.

**Steps**
1. Add migration and bump `SCHEMA_VERSION`; update queries/model/conversions.
2. Add the four sync tests and adjust any schema-version assertions.

**Verification**
- GitHub Actions `CI` → `Server` job runs `bash scripts/ci-server.sh` (`cargo fmt
  --check`, clippy `-D warnings`, `cargo test`) → all green.

**Commit**
`feat(server): sync nullable youtube_id (schema v3)`

### Task 1.4 — Carry `youtube_id` through app sync and app-data archives (v3)

**Files**
- `app/src/main/java/dev/benyamin/lethe/data/sync/SyncModels.kt`
- `app/src/main/java/dev/benyamin/lethe/data/sync/MutationBuilder.kt`
- `app/src/main/java/dev/benyamin/lethe/data/sync/SyncApply.kt`
- `app/src/main/java/dev/benyamin/lethe/data/sync/ConflictResolver.kt`
- `app/src/main/java/dev/benyamin/lethe/data/sync/MergeManager.kt` (payload construction)
- `app/src/main/java/dev/benyamin/lethe/data/backup/ArchiveModels.kt`
- `app/src/main/java/dev/benyamin/lethe/data/backup/AppDataArchive.kt` (only if version gate needs change)
- `app/src/test/java/dev/benyamin/lethe/data/sync/SyncEngineTest.kt`,
  `ConflictResolverTest.kt`, `app/src/test/java/dev/benyamin/lethe/data/backup/AppDataArchiveTest.kt`,
  `app/src/test/java/dev/benyamin/lethe/data/library/MergeManagerTest.kt`,
  `app/src/test/java/dev/benyamin/lethe/data/TestData.kt`

**Interfaces**
- `TrackPayload`:
  ```kotlin
  @SerialName("youtube_id") val youtubeId: String? = null,
  ```
- `MutationBuilder.trackPayload` passes `track.youtubeId`; `SyncApply.applyRemoteTrack`
  and `toTrackEntity` copy `payload.youtubeId`; conflict resolution and merge payloads
  keep a non-null `youtubeId` (`local.youtubeId ?: remote.youtubeId`) without adding
  a conflict field/UI row.
- `ArchiveModels.kt`: `APP_DATA_VERSION = 3`; `ArchiveTrack` adds
  `val youtubeId: String? = null`; `toArchive()`/`toEntity()` copy it.
- Tests: sync payload round-trip includes `youtube_id`; conflict/merge preserved;
  archive v2 (no field) restores, v3 round-trips `youtubeId`.

**Steps**
1. Add payload field and update every `TrackPayload(...)` construction site found via
   `grep -rn "TrackPayload(" app/src` including test helpers.
2. Update archive models/version and tests; ensure download queue/history is not
   serialized in archives.

**Verification**
- GitHub Actions `CI` → `bash scripts/ci-android.sh` → `BUILD SUCCESSFUL` with updated
  JVM tests passing.

**Commit**
`feat(sync): round-trip youtube_id and archive it (v3)`

## Phase 2 — On-device engine, importer and queue

### Task 2.1 — Implement URL validation, yt-dlp bridge and FFmpegKit conversion

**Files**
- `app/src/main/python/lethe_downloader.py` (full implementation)
- `app/src/main/java/dev/benyamin/lethe/data/download/DownloadEngine.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/data/download/YouTubeLinks.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/data/download/ChaquopyDownloadEngine.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/data/download/FfmpegKitConverter.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/data/download/DownloadErrors.kt` (or inside models)
- `app/src/main/java/dev/benyamin/lethe/di/DownloadModule.kt` (new)
- `app/src/test/java/dev/benyamin/lethe/data/download/YouTubeLinksTest.kt` (new)
- `app/src/test/java/dev/benyamin/lethe/data/download/DownloadPreviewJsonTest.kt` (new)
- `app/src/androidTest/java/dev/benyamin/lethe/download/AudioConverterTest.kt` (new)

**Interfaces**
- `YouTubeLinks.kt`:
  ```kotlin
  sealed interface ValidYouTubeLink {
      val url: String
      data class Video(val videoId: String, override val url: String) : ValidYouTubeLink
      data class Playlist(val playlistId: String, override val url: String) : ValidYouTubeLink
  }
  object YouTubeLinks {
      fun parse(raw: String): ValidYouTubeLink?
  }
  ```
  Accepts `https` URLs on `youtube.com`, `www.youtube.com`, `m.youtube.com`,
  `music.youtube.com`, `youtu.be`; video from `watch?v=`, `/shorts/<id>`,
  `youtu.be/<id>`, `/live/<id>`; playlist from `/playlist?list=`; watch URLs with
  `list` resolve to a single `Video`; rejects other schemes/hosts/ids. Canonical URL
  is `https://www.youtube.com/watch?v=<id>` or `https://www.youtube.com/playlist?list=<id>`.
- `DownloadEngine.kt`:
  ```kotlin
  data class PreviewEntry(
      val youtubeId: String,
      val title: String,
      val artist: String,
      val durationMs: Long,
      val playlistIndex: Int?,
      val inLibrary: Boolean = false,
  )
  data class DownloadPreview(
      val kind: PreviewKind,
      val id: String,
      val title: String,
      val channel: String,
      val durationMs: Long,
      val thumbnailUrl: String?,
      val entries: List<PreviewEntry>,
      val skippedUnavailable: Int,
  )
  sealed interface PreviewResult {
      data class Success(val preview: DownloadPreview) : PreviewResult
      data class Failure(val error: DownloadErrorKind) : PreviewResult
  }
  class EngineCallbacks(
      private val progress: (percent: Int, etaSeconds: Long?) -> Unit,
      private val cancelled: () -> Boolean,
  ) {
      fun onProgress(percent: Int, etaSeconds: Long?) = progress(percent, etaSeconds)
      fun isCancelled(): Boolean = cancelled()
  }
  data class EngineDownload(
      val file: File,
      val title: String,
      val artist: String,
      val durationMs: Long,
      val thumbnailUrl: String?,
      val uploadYear: Int?,
  )
  interface PreviewEngine { suspend fun fetch(url: String): PreviewResult }
  interface TrackDownloadEngine {
      suspend fun download(
          link: ValidYouTubeLink,
          entry: PreviewEntry,
          workingDir: File,
          callbacks: EngineCallbacks,
      ): EngineDownload
  }
  interface AudioConverter {
      suspend fun convert(
          input: File,
          format: DownloadFormat,
          durationMs: Long,
          workingDir: File,
          onProgress: (Int) -> Unit,
      ): File
  }
  ```
- Python module `lethe_downloader.py`:
  ```python
  def fetch_preview(url: str, js_runtime: str) -> str
  def download_audio(url: str, youtube_id: str, working_dir: str, js_runtime: str, callbacks) -> str
  ```
  Both always return JSON:
  - preview success `{"ok": true, "kind": "playlist|video", "id": "...", "title": "...",
    "channel": "...", "duration_ms": 0, "thumbnail_url": "...|null", "entries":
    [{"youtube_id": "...", "title": "...", "artist": "...", "duration_ms": 0,
    "playlist_index": 1|null}], "skipped_unavailable": 0}`; errors
    `{"ok": false, "error": "offline|invalid|unavailable|empty_playlist|extraction"}`.
  - download success `{"ok": true, "file": "/abs/path", "title": "...", "artist": "...",
    "duration_ms": 0, "thumbnail_url": "...|null", "upload_year": 2024|null}`; errors
    `{"ok": false, "error": "offline|unavailable|extraction|cancelled"}`.
  Python uses `yt_dlp.YoutubeDL` with config disabled (`ignoreconfig`, quiet,
  no_warnings), flat extraction (`extract_flat="in_playlist"`) for playlist URLs,
  `noplaylist=True`, `skip_download=True` for preview, bestaudio selection +
  `outtmpl` in `working_dir` for downloads, EJS/quickjs via the equivalent of
  `--js-runtimes quickjs:<js_runtime>`, progress hooks calling
  `callbacks.onProgress(percent, etaSeconds)` and raising on `callbacks.isCancelled()`.
  It filters unavailable/live/upcoming entries (`live_status` in `is_live`,
  `is_live_starting`, `is_upcoming`) and counts them in `skipped_unavailable`; flat
  entries lacking uploader use the playlist channel; errors map without exposing raw
  yt-dlp text.
- `ChaquopyDownloadEngine` implements both interfaces, converts JSON with
  `kotlinx.serialization`, runs on `Dispatchers.IO`, computes the qjs path as
  `File(context.applicationInfo.nativeLibraryDir, "libqjs.so")`, maps `ok=false`
  errors to `PreviewResult.Failure`/`DownloadFailureException`, and maps Python
  exceptions to `Extraction` (or `Offline` when the error message indicates network
  failure only internally — never surfaced).
- `FfmpegKitConverter.apply` commands (all prefixed `-y -hide_banner -nostdin`):
  - MP3: `-i <input> -vn -c:a libmp3lame -b:a 320k <working>/converted.mp3`
  - M4A: `-i <input> -vn -c:a aac -b:a 256k -movflags +faststart <working>/converted.m4a`
  - Opus: `-i <input> -vn -c:a libopus -b:a 160k <working>/converted.opus`
  - Original: probe with `FFprobeKit.getMediaInformation(input)`; AAC → `-c:a copy`
    to `converted.m4a`; Opus → `-c:a copy` to `converted.opus`; anything else →
    Opus 160 command to `converted.opus`.
  Uses `FFmpegKit.executeAsync` with completion/statistics callbacks converted to a
  suspending call; `statistics.time` / `durationMs` gives 0..100 progress; cancellation
  calls `FFmpegKit.cancel(sessionId)`; non-success throws
  `DownloadFailureException(DownloadErrorKind.Conversion)`.
- `DownloadModule`: `@Binds` `PreviewEngine`/`TrackDownloadEngine` to
  `ChaquopyDownloadEngine`, `AudioConverter` to `FfmpegKitConverter` (both `@Singleton`).

**Steps**
1. Implement URL parser and tests first.
2. Implement Python module; verify JSON contract through mapper tests and the
   instrumented smoke test.
3. Implement Chaquopy engine + JSON mapping; ensure no raw output is exposed/logged.
4. Implement FFmpegKit converter; add `AudioConverterTest` converting
   `androidTest/assets/audio/sample.wav` to MP3/M4A/Opus and asserting files exist
   with non-zero size and zero/known return codes.

**Verification**
- GitHub Actions `CI` → `bash scripts/ci-android.sh` → `BUILD SUCCESSFUL`; JVM
  `YouTubeLinksTest` and `DownloadPreviewJsonTest` pass.
- Nightly/approved emulator `AudioConverterTest` + `DownloadEngineSmokeTest` pass;
  `git diff --check` clean.

**Commit**
`feat(download): add yt-dlp bridge and FFmpegKit conversion`

### Task 2.2 — Add download naming, metadata mapping, thumbnail fetching and library importer

**Files**
- `app/src/main/java/dev/benyamin/lethe/data/library/ImportManager.kt` (extract shared path helper)
- `app/src/main/java/dev/benyamin/lethe/data/library/ImportModels.kt` or new `LibraryPaths.kt` helper
- `app/src/main/java/dev/benyamin/lethe/data/download/DownloadPaths.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/data/download/DownloadMetadata.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/data/download/ThumbnailFetcher.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/data/download/DownloadImporter.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/data/library/LibraryStorage.kt` (add `downloadWorkDir`)
- `app/src/main/java/dev/benyamin/lethe/di/DownloadModule.kt` (bind fetcher)
- `app/src/test/java/dev/benyamin/lethe/data/download/DownloadPathsTest.kt` (new)
- `app/src/test/java/dev/benyamin/lethe/data/download/DownloadMetadataTest.kt` (new)
- `app/src/test/java/dev/benyamin/lethe/data/download/DownloadImporterTest.kt` (new)
- `app/src/test/java/dev/benyamin/lethe/data/library/ImportManagerTest.kt`, `TestLibraryStorage`

**Interfaces**
- `LibraryStorage` gains `val downloadWorkDir: File`; `AndroidLibraryStorage` returns
  `File(context.filesDir, "download-work").apply { mkdirs() }`; test storage maps it
  into its temp root.
- Shared helper extracted from `ImportManager` (same behavior):
  ```kotlin
  internal fun uniqueRelativePath(storage: LibraryStorage, relativePath: String, hash: String): String
  ```
- `DownloadPaths.kt`:
  ```kotlin
  object DownloadPaths {
      fun relativePath(
          kind: PreviewKind,
          playlistTitle: String?,
          channel: String,
          playlistIndex: Int?,
          title: String,
          extension: String,
      ): String
  }
  ```
  Playlist: `Downloads/<sanitize(playlistTitle ?: channel)>/<%02d - sanitize(title)>.<ext>`;
  Video: `Downloads/<sanitize(channel.ifBlank { "YouTube" })>/<sanitize(title)>.<ext>`;
  extension lowercase; `"Downloads"` literal root.
- `DownloadMetadata.kt`:
  ```kotlin
  data class DownloadTrackMetadata(
      val youtubeId: String,
      val title: String,
      val artist: String,
      val album: String,
      val albumArtist: String,
      val trackNo: Int?,
      val year: Int?,
  )
  fun downloadTrackMetadata(
      kind: PreviewKind,
      playlistTitle: String?,
      channel: String,
      entryTitle: String,
      entryArtist: String?,
      playlistIndex: Int?,
      uploadYear: Int?,
      youtubeId: String,
  ): DownloadTrackMetadata
  fun DownloadTrackMetadata.toNativeTags(artwork: ByteArray?): NativeTags
  ```
- `ThumbnailFetcher`:
  ```kotlin
  interface ThumbnailFetcher { suspend fun fetch(url: String): ByteArray? }
  @Singleton class OkHttpThumbnailFetcher @Inject constructor(...) : ThumbnailFetcher
  ```
  Downloads with OkHttp, accepts bytes passing `validateArtwork`, otherwise decodes with
  `BitmapFactory` and JPEG-compresses (`quality = 90`) if ≤ 10 MB; returns null on any
  failure. `DownloadModule` binds the interface.
- `DownloadImporter`:
  ```kotlin
  sealed interface ImportOutcome {
      data class Imported(val trackId: String, val blobHash: String, val artworkHash: String?) : ImportOutcome
      data class LinkedExisting(val trackId: String, val blobHash: String, val artworkHash: String?) : ImportOutcome
      data class Duplicate(val existingTrackId: String) : ImportOutcome
  }
  data class ImportRequest(
      val youtubeId: String,
      val metadata: DownloadTrackMetadata,
      val durationMs: Long,
      val format: DownloadFormat,
      val sourceFile: File,
      val thumbnailUrl: String?,
      val embedTags: Boolean,
      val relativePath: String,
  )
  @Singleton
  class DownloadImporter @Inject constructor(
      private val storage: LibraryStorage,
      private val trackDao: TrackDao,
      private val tagReader: TagReader,
      private val artworkRepository: ArtworkRepository,
      private val thumbnailFetcher: ThumbnailFetcher,
      private val fileWriter: TagFileWriter,
      private val blobHasher: BlobHasher,
      private val folderIndexer: FolderIndexer,
      private val uploadQueue: UploadQueue,
      private val syncTrigger: SyncTrigger,
      private val clock: Clock,
  ) {
      suspend fun import(request: ImportRequest): ImportOutcome
  }
  ```
  Flow: fetch thumbnail best-effort → `ArtworkRepository.importOrNull` (artworkHash);
  if `embedTags`, call `fileWriter.write(sourceFile, metadata.toNativeTags(artworkBytes))`
  (failure throws `DownloadFailureException(Conversion)`); compute final SHA-256; read
  tags/properties with `tagReader.read(sourceFile)` for duration/sample/bitrate
  fallbacks; check `trackDao.getAnyByBlobHash(hash)`:
  - existing with null/blank `youtubeId` → upsert copy with `youtubeId`, `updatedAt`,
    `dirty = true`; return `LinkedExisting`;
  - existing with different `youtubeId` → `Duplicate(trackId)`;
  - new → create `TrackEntity` with `id = trackIdForSha256(hash)`, metadata,
    `youtubeId`, format, relativePath (collision-safe via `uniqueRelativePath`), file
    moved under `storage.fileFor`, fileSize, blobHash, artworkHash, timestamps, dirty;
    insert; `uploadQueue.enqueue(trackId)`; `syncTrigger.request(foreground = false)`;
    `folderIndexer.rebuild()`; return `Imported`. Cleanup of source/temp is the
    caller's pipeline responsibility; importer moves the file into the library.

**Steps**
1. Extract shared unique-path helper and update ImportManager/tests.
2. Implement paths/metadata/fetcher/importer with fakes; cover embed on/off, name
   collisions, hash link/duplicate, artwork fallback.
3. Wire bindings in `DownloadModule`.

**Verification**
- GitHub Actions `CI` → `bash scripts/ci-android.sh` → `BUILD SUCCESSFUL`; new JVM
  tests pass (`DownloadPathsTest`, `DownloadMetadataTest`, `DownloadImporterTest`,
  updated `ImportManagerTest`).

**Commit**
`feat(download): import downloaded audio into the library`

### Task 2.3 — Persist and run the download queue, worker, notifications, cancellation and retry

**Files**
- `app/src/main/java/dev/benyamin/lethe/data/download/DownloadRepository.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/data/download/DownloadPipeline.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/data/download/DownloadQueueRunner.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/data/download/DownloadActiveJobs.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/data/download/DownloadManager.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/work/DownloadWorker.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/work/DownloadScheduler.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/work/DownloadNotifications.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/data/library/DeleteManager.kt` (history cleanup)
- `app/src/main/java/dev/benyamin/lethe/data/library/MergeManager.kt` (history cleanup)
- `app/src/main/java/dev/benyamin/lethe/data/sync/SyncApply.kt` (remote delete cleanup)
- `app/src/main/res/values/strings.xml` (notification strings)
- `app/src/test/java/dev/benyamin/lethe/data/download/DownloadRepositoryTest.kt` (new)
- `app/src/test/java/dev/benyamin/lethe/data/download/DownloadPipelineTest.kt` (new)
- `app/src/test/java/dev/benyamin/lethe/data/download/DownloadQueueRunnerTest.kt` (new)
- `app/src/test/java/dev/benyamin/lethe/data/TestDaos.kt` (fake DAO/clock helpers)

**Interfaces**
- `DownloadRepository`:
  ```kotlin
  @Singleton
  class DownloadRepository @Inject constructor(private val dao: DownloadDao, private val clock: Clock) {
      fun observeActive(): Flow<List<DownloadItemEntity>>
      fun observeRecent(limit: Int = 20): Flow<List<DownloadItemEntity>>
      fun observeBatchItems(batchId: String): Flow<List<DownloadItemEntity>>
      suspend fun insertAll(items: List<DownloadItemEntity>)
      suspend fun claimNextQueued(): DownloadItemEntity?  // Mutex; Queued→Downloading, startedAt/updatedAt now
      suspend fun updateProgress(id: String, status: DownloadItemStatus, progress: Int, etaSeconds: Long?)
      suspend fun markCompleted(id: String, trackId: String, blobHash: String?, artworkHash: String?)
      suspend fun markFailed(id: String, error: DownloadErrorKind)
      suspend fun retry(id: String): Boolean              // Failed→Queued reset error/progress
      suspend fun deleteQueuedOrFailed(id: String): Boolean
      suspend fun deleteById(id: String)
      suspend fun deleteActiveAndQueued()
      suspend fun resetInFlight()
      suspend fun pruneCompleted(keep: Int = 20)
      suspend fun clearRecent()
      suspend fun deleteHistoryForTracks(trackIds: List<String>)
      suspend fun getById(id: String): DownloadItemEntity?
  }
  ```
  `insertAll` and transitions also prune completed rows after completion; all updates
  set `updatedAt = clock.now()`.
- `DownloadPipeline`:
  ```kotlin
  sealed interface PipelineOutcome {
      data class Completed(val trackId: String, val blobHash: String?, val artworkHash: String?) : PipelineOutcome
      data class Failed(val error: DownloadErrorKind) : PipelineOutcome
  }
  @Singleton
  class DownloadPipeline @Inject constructor(
      private val engine: TrackDownloadEngine,
      private val converter: AudioConverter,
      private val importer: DownloadImporter,
      private val repository: DownloadRepository,
      private val storage: LibraryStorage,
      private val clock: Clock,
      private val retryDelayMs: Long = 2_000L,
  ) {
      suspend fun process(
          item: DownloadItemEntity,
          onProgress: suspend (DownloadItemStatus, Int, Long?) -> Unit,
      ): PipelineOutcome
  }
  ```
  Behavior: reset/create per-item work dir under `storage.downloadWorkDir/<item.id>`;
  recheck live `youtubeId` first (mark completed with `LinkedExisting` result if found);
  download with 0–80 % mapping + one automatic retry after `retryDelayMs` on `Offline`;
  convert 80–95 % (Opus/M4A/MP3/Original per D23/D52); compute `relativePath` with
  `DownloadPaths.relativePath(item.kind, item.playlistTitle, item.channel,
  item.playlistIndex, item.title, convertedFile.extension.lowercase())` and metadata
  with `downloadTrackMetadata(...)` using the engine's `uploadYear`; import 95–100 %,
  thumbnail best-effort, skip tags if `embedTags=false`; map exceptions
  (`Unavailable`/`Extraction`/`Conversion`/`Storage`/`Duplicate`/`Unknown`) to
  `PipelineOutcome.Failed`; delete work dir in `finally`. Cancellation throws
  `CancellationException` after cleanup.
- `DownloadActiveJobs`: `@Singleton` registry `fun register(id, job)`,
  `fun unregister(id)`, `fun cancel(id): Boolean`, `fun cancelAll()`.
- `DownloadQueueRunner`:
  ```kotlin
  @Singleton
  class DownloadQueueRunner @Inject constructor(
      private val repository: DownloadRepository,
      private val pipeline: DownloadPipeline,
      private val preflight: StoragePreflight,
      private val activeJobs: DownloadActiveJobs,
      private val storage: LibraryStorage,
      private val clock: Clock,
  ) {
      suspend fun run(onChanged: suspend () -> Unit)
  }
  ```
  `run` resets in-flight rows, clears `downloadWorkDir`, then runs two worker loops
  inside a supervisor scope. Each claim checks `preflight.assess(0)`; if short and a
  queued item exists, marks that item Failed(Storage), sets a stopped flag, and no
  further items claim; otherwise claims via repository and executes pipeline with a
  per-item child job registered in activeJobs (per-item cancel deletes the row and
  lets the other loop continue). Completed/Failed updates call `onChanged`; complete
  pruning runs; queued items remain after a storage stop.
- `DownloadManager`:
  ```kotlin
  @Singleton
  class DownloadManager @Inject constructor(
      private val repository: DownloadRepository,
      private val activeJobs: DownloadActiveJobs,
      private val scheduler: DownloadScheduler,
      private val clock: Clock,
  ) {
      suspend fun enqueue(preview: DownloadPreview, selected: List<PreviewEntry>, options: DownloadOptions, sourceUrl: String)
      suspend fun retry(itemId: String)
      suspend fun cancelItem(itemId: String)
      suspend fun cancelAll()
      suspend fun clearRecent()
      fun ensureRunning()
  }
  ```
  `enqueue` creates one batch id and `batchTotal = selected.size`, builds
  `DownloadItemEntity` rows (`id = UUID.randomUUID()`, snapshots options/metadata,
  batchId/batchTotal, status Queued, timestamps), inserts then `scheduler.enqueue()`.
  `cancelItem`: cancel via activeJobs if active (worker deletes row) else delete row
  if queued/failed; `cancelAll`: `repository.deleteActiveAndQueued()` and
  `scheduler.cancel()`; `ensureRunning` enqueues if active rows exist.
- `DownloadWorker` (HiltWorker): sets foreground via `DownloadNotifications`, calls
  `DownloadQueueRunner.run`, updates notification from `repository.observeActive()`
  (or runner callback), and on `CancellationException` uses `NonCancellable` to delete
  active/queued rows and clear notification before rethrowing. Returns `Result.success`
  when queue drains or pauses on storage.
- `DownloadScheduler` (@Singleton): unique work name `"youtube-downloads"`,
  `ExistingWorkPolicy.KEEP`, `NetworkType.CONNECTED`, DataSync foreground service
  type; `enqueue()`/`cancel()`.
- `DownloadNotifications`: channel id `"downloads"`, name
  `download_notification_channel_name` ("YouTube downloads"), description
  `download_notification_channel_description`; low-importance channel; notification
  title `download_notification_title` ("Downloading music"), content
  `download_notification_progress` ("%1$d downloading · %2$d queued"), ongoing
  progress bar of active items, small icon `ic_download`, Cancel action via
  `WorkManager.createCancelPendingIntent(workId)`.
- History cleanup: `DeleteManager` and `MergeManager` call
  `repository.deleteHistoryForTracks(...)` (or DAO) for deleted/merged loser tracks;
  `SyncApply` remote deletes also remove matching history rows; `observeRecent` is
  the source of Recent.

**Steps**
1. Implement repository and pipeline with fakes; tests for state transitions, prunes,
   retry-once, cancellation, duplicate/linked/imported outcomes, format args, storage.
2. Implement runner/worker/scheduler/notifications and manager; register through Hilt
   (no new module needed for @HiltWorker if constructor injected).
3. Wire delete/merge/sync cleanup and add regression tests in existing delete/merge/
   sync tests.
4. Confirm no raw output/URL logging.

**Verification**
- GitHub Actions `CI` → `bash scripts/ci-android.sh` → `BUILD SUCCESSFUL`; JVM
  `DownloadRepositoryTest`, `DownloadPipelineTest`, `DownloadQueueRunnerTest`,
  `DeleteManagerTest`, `MergeManagerTest` pass.
- No instrumented smoke needed beyond Task 1.1; worker paths are covered by unit
  tests with fakes.

**Commit**
`feat(download): run persisted download queue in a foreground worker`

## Phase 3 — UI and navigation

### Task 3.1 — Build the Download screen and ViewModel with all mockup states

**Files**
- `app/src/main/java/dev/benyamin/lethe/ui/download/DownloadScreen.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/ui/download/DownloadViewModel.kt` (new)
- `app/src/main/java/dev/benyamin/lethe/ui/download/DownloadUiModels.kt` (new, or in screen file)
- `app/src/main/res/values/strings.xml` (all download UI/error/time strings)
- `app/src/test/java/dev/benyamin/lethe/ui/download/DownloadViewModelTest.kt` (new)
- `app/src/androidTest/java/dev/benyamin/lethe/ui/DownloadUiTest.kt` (new)

**Interfaces**
- `DownloadUiState` / actions:
  ```kotlin
  data class DownloadUiState(
      val link: String = "",
      val fetch: DownloadFetchUi = DownloadFetchUi.Idle,
      val options: DownloadOptions = DownloadOptions(),
      val active: List<DownloadItemUi> = emptyList(),
      val activeSummary: ActiveBatchUi? = null,
      val completionSummary: CompletionBatchUi? = null,
      val recent: List<RecentDownloadUi> = emptyList(),
  )
  sealed interface DownloadFetchUi {
      data object Idle : DownloadFetchUi
      data object Fetching : DownloadFetchUi
      data class Preview(val preview: PreviewUi) : DownloadFetchUi
      data class Error(val error: DownloadErrorKind) : DownloadFetchUi
  }
  data class PreviewUi(
      val kind: PreviewKind, val title: String, val channel: String,
      val thumbnailUrl: String?, val totalDurationMs: Long,
      val skippedUnavailable: Int, val expanded: Boolean,
      val entries: List<PreviewEntryUi>, val selectedCount: Int, val inLibraryCount: Int,
  )
  data class PreviewEntryUi(
      val youtubeId: String, val title: String, val artist: String,
      val durationMs: Long, val playlistIndex: Int?, val inLibrary: Boolean, val selected: Boolean,
  )
  data class DownloadItemUi(
      val id: String, val youtubeId: String, val title: String, val artist: String,
      val status: DownloadItemStatus, val progress: Int, val etaSeconds: Long?,
      val error: DownloadErrorKind?,
  )
  data class ActiveBatchUi(val total: Int, val done: Int, val queued: Int, val progress: Int)
  data class CompletionBatchUi(val tracksAdded: Int, val title: String, val embedTags: Boolean)
  data class RecentDownloadUi(
      val id: String, val trackId: String, val title: String, val artist: String,
      val artworkHash: String?, val completedAt: Long,
  )
  data class DownloadActions(
      val back: () -> Unit,
      val setLink: (String) -> Unit,
      val fetch: () -> Unit,
      val retryFetch: () -> Unit,
      val clearLink: () -> Unit,
      val toggleOptions: () -> Unit,
      val setFormat: (DownloadFormat) -> Unit,
      val setEmbedTags: (Boolean) -> Unit,
      val toggleExpanded: () -> Unit,
      val toggleEntry: (String) -> Unit,
      val toggleSelectAll: () -> Unit,
      val startDownload: () -> Unit,
      val cancelItem: (String) -> Unit,
      val retryItem: (String) -> Unit,
      val cancelAll: () -> Unit,
      val clearRecent: () -> Unit,
  )
  @Composable
  fun DownloadScreen(state: DownloadUiState, actions: DownloadActions, modifier: Modifier = Modifier)
  ```
- `DownloadViewModel` (`@HiltViewModel`) constructor:
  ```kotlin
  @HiltViewModel
  class DownloadViewModel @Inject constructor(
      private val previewEngine: PreviewEngine,
      private val manager: DownloadManager,
      private val settings: SettingsRepository,
      private val repository: DownloadRepository,
      private val trackDao: TrackDao,
  ) : ViewModel() {
      val state: StateFlow<DownloadUiState>
      val actions: DownloadActions
  }
  ```
  - Fetches only after `YouTubeLinks.parse(link) != null`; invalid/blank link yields
    `DownloadFetchUi.Error(InvalidLink)` (blank input keeps Fetch disabled). The
    ViewModel retains the last `DownloadPreview` returned by the engine for
    `manager.enqueue`.
  - On preview success, marks entries with `trackDao.getLiveYouTubeIds()`, leaves
    in-library entries unchecked, selects all others; opens as `expanded = false`;
    Options section starts collapsed and toggles locally in ViewModel.
  - Selection: in-library rows cannot toggle; toggling updates `selectedCount`; Select
    all switches to Deselect all when all selectable rows are selected; `startDownload`
    calls `manager.enqueue(preview, selectedEntries, options, currentLink)` and clears
    link/preview.
  - Options changes call `settings.setDownloadOptions`; defaults/persisted values flow
    into `DownloadUiState.options`. If every preview entry is in-library on fetch,
    show `Error(AllInLibrary)`; zero selected disables Download.
  - Active/batch/completion summaries: combines `repository.observeActive()`,
    `observeRecent()`, and per-batch queries: `activeSummary` from the queue batch
    (`total`, `done`, `queued`, overall `progress`), `completionSummary` for the latest
    completed batch only when no active/failed items exist; `recent` maps the newest 20
    with artwork/track info/timestamps.
  - `clearLink`, `retryFetch`, `toggleEntry`, `toggleExpanded`, `cancelItem`,
    `retryItem`, `cancelAll`, `clearRecent` call the matching manager/settings methods.
- `DownloadScreen` uses `ChromeScreen` with a back `IconButton` (`ic_back`, tag
  `download-back`) + `headlineMedium` "Download" header; `LazyColumn` content padding
  start/end 16, top `topInset + 8.dp`, bottom 16 dp. Sections in order match the
  mockup: Link field + Fetch; Options `glassSub` panel (collapsed summary/expanded
  format segmented + embed switch); Fetching loading panel / Preview `glassPanel`
  (cover, title, channel, meta with skipped-unavailable note, Select all/Deselect all,
  entries with checkbox rows and In library chip at 38% opacity/disabled, Show all N
  tracks, full-width primary Download button); Active section (`glassPanel`/`accentPanel`
  with summary bar, per-item rows, progress, cancel/remove/Retry, Cancel all) or
  Downloaded `accentPanel` summary; Recent section (`glassSub` panel, Clear, rows with
  artwork/title/artist/relative time, empty state).
  Test tags: `download-link`, `download-fetch`, `download-options-toggle`,
  `download-format-<wire>`, `download-embed-tags`, `download-preview`,
  `download-entry-<youtubeId>`, `download-select-all`, `download-start`,
  `download-show-all`, `download-active-row-<id>`, `download-retry-<id>`,
  `download-cancel-<id>`, `download-cancel-all`, `download-recent-row-<id>`,
  `download-clear-recent`, `download-downloaded-summary`.
- `strings.xml` adds all copy from the mockup: `download_title`, link label/
  placeholder/helper/fetch/fetching/try again/retry/clear link, options strings
  (summary/format/embed), preview strings (`download_preview_meta`,
  `download_preview_selected`, `download_preview_skipped_unavailable`,
  `download_select_all`, `download_deselect_all`, `download_show_all`,
  `download_in_library`, plurals `download_start_count`,
  `download_duration_unknown` ("--:--") for entries with
  `durationMs <= 0`), active/recent strings, relative-time strings
  (`download_time_just_now`, minute/hour plurals, `download_time_yesterday`), mapped
  error strings (`download_error_offline`, `download_error_invalid_link`,
  `download_error_unavailable`, `download_error_empty_playlist`,
  `download_error_all_in_library`, `download_error_extraction`,
  `download_error_conversion`, `download_error_storage`, `download_error_duplicate`,
  `download_error_unknown`), and notification strings from Task 2.3. Use existing
  `detail_back` for Back if present.

**Steps**
1. Add UI models/strings first; build composables with static states matching
   `docs/mockups/downloads.html` and compare against the Dark shots (fonts, spacing,
   panel tiers, accent panels, disabled 38%, error/helper styles).
2. Wire ViewModel flows/actions; keep UI state immutable and no TrackEntity in UI.
3. Add JVM ViewModel tests (fake preview engine/manager/settings/repository/dao) and
   instrumented Compose tests rendering each state with fake state/actions, including
   disabled in-library row, failed + Retry, completion summary, Clear, and options
   toggle. Verify every action callback and test tag.

**Verification**
- GitHub Actions `CI` → `bash scripts/ci-android.sh` → `BUILD SUCCESSFUL`; JVM
  `DownloadViewModelTest` passes; lint has no hard-coded English in composables.
- Nightly/approved emulator `DownloadUiTest` passes.

**Commit**
`feat(ui): add YouTube download page`

### Task 3.2 — Open the Download page from the Library top bar

**Files**
- `app/src/main/java/dev/benyamin/lethe/navigation/Destinations.kt`
- `app/src/main/java/dev/benyamin/lethe/navigation/LetheNavHost.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/LibraryScreen.kt`
- `app/src/main/java/dev/benyamin/lethe/ui/library/LibraryViewModel.kt` (`LibraryActions` field)
- `app/src/main/java/dev/benyamin/lethe/ui/LetheScaffold.kt` (only if mini-player rule needs a test)
- `app/src/test/java/dev/benyamin/lethe/navigation/DestinationsTest.kt`
- `app/src/test/java/dev/benyamin/lethe/ui/ScaffoldVisibilityTest.kt`
- `app/src/androidTest/java/dev/benyamin/lethe/NavigationTest.kt`

**Interfaces**
- `Destination.Download` object with `override val route = "download"`.
- `LibraryActions` gains `val openDownload: () -> Unit`.
- `LibraryScreen` normal top-bar actions add an icon-only `IconButton` using
  `R.drawable.ic_download` before the Search button: contentDescription
  `stringResource(R.string.download_title)` ("Download"), testTag
  `library-download`, onClick `actions.openDownload`.
- `LetheNavHost` registers `composable(Destination.Download.route)` creating
  `DownloadViewModel`, observing state, calling `DownloadViewModel.actions`; `back`
  calls `navController.popBackStack()`; Library passes
  `openDownload = { navController.navigate(Destination.Download.route) }`.
- Existing mini-player rule is unchanged; add a `ScaffoldVisibilityTest` case that
  `shouldShowMiniPlayer("download", selectionActive = false, hasTrack = true)` is true.
- `NavigationTest` covers: Download icon visible in Library top bar, tap opens page
  with "Download" header/back, back returns to Library; five bottom destinations
  unchanged.

**Steps**
1. Add destination and wire `LibraryActions.openDownload` through `LibraryViewModel`,
   `LibraryScreen`, and `LetheNavHost` (update all constructors/tests).
2. Add navigation/UI tests and run verification.

**Verification**
- GitHub Actions `CI` → `bash scripts/ci-android.sh` → `BUILD SUCCESSFUL`; JVM
  `DestinationsTest`/`ScaffoldVisibilityTest` pass.
- Nightly/approved emulator `NavigationTest` passes.

**Commit**
`feat(ui): open Download page from the Library top bar`

## Phase 4 — Documentation, licenses and final verification

### Task 4.1 — Update docs, privacy wording, licenses and release requirements

**Files**
- `README.md`
- `AGENTS.md`
- `docs/architecture.md`
- `docs/server.md`
- `docs/release.md`
- `docs/licenses.md`
- `NOTICE`
- `app/src/main/res/values/strings.xml` (`about_license_entries`)
- `docs/mockups/decisions.md` (only if recording the post-approval UI notes is useful;
  otherwise leave approved addendum unchanged)

**Interfaces / content**
- README: add YouTube Download feature bullet; requirements update to Python 3.13 for
  Android builds and 64-bit (arm64-v8a/x86_64) APK note; privacy section wording updated
  so it states the app contacts YouTube only when fetching/downloading and uses no
  account/cookies/telemetry; server schema note.
- AGENTS.md: repository layout (`app/src/main/python`, `third_party/quickjs-ng`, new
  download package/work), build commands and Python 3.13 requirement, 64-bit ABI
  convention, download pipeline/queue/sync `youtubeId` conventions, privacy wording,
  dependency/license notes (Chaquopy MIT, FFmpegKit LGPL-3.0, quickjs-ng MIT, no
  mutagen).
- docs/architecture.md: Download pipeline diagram/components, local queue worker,
  Room v6/server v3 `youtube_id`, deleted "no network call before server" wording and
  updated privacy/network statement.
- docs/server.md: schema 3 forward-only upgrade note, `youtube_id` preserves on older
  payloads; no new env/ports; server still optional.
- docs/release.md: Python 3.13 build requirement, ABI list arm64-v8a/x86_64, qjs/
  FFmpegKit/Chaquopy packaging notes.
- docs/licenses.md + NOTICE: add Chaquopy 17.2.0 (MIT), Python 3.13 (PSF-2.0), yt-dlp
  2026.12.12 (Unlicense), yt-dlp-ejs 0.9.0 (Unlicense/MIT/ISC), brotli 1.2.1 (MIT),
  certifi 2026.11.20 (MPL-2.0), pycryptodomex 3.24.2 (Unlicense/BSD), requests 2.34.2
  (Apache-2.0), urllib3 2.8.1 (MIT), websockets 17.4 (BSD-3-Clause), quickjs-ng 0.18.0
  (MIT, vendored in `third_party/quickjs-ng`), ffmpeg-kit-audio 8.1.7 (LGPL-3.0) and
  its FFmpeg/lame/opus components; explicit note that mutagen is not shipped; update
  `about_license_entries` accordingly (no GPL mutagen).
- Do not bump `appVersionName`/`appVersionCode`/server version, no CHANGELOG release
  entry, no tag.

**Steps**
1. Update each doc/notice/string; verify facts against gradle/libs and Python package
   metadata.
2. Confirm README/AGENTS links still resolve and privacy statements agree in all docs.

**Verification**
- GitHub Actions `CI` → both `Android` and `Server` jobs green after all changes.
- Read-through checks: `grep -R "no network call\|Nothing is sent anywhere\|Nothing
  leaves this device" README.md AGENTS.md docs/` shows only accurate privacy wording;
  no doc claims the server runs yt-dlp or that 32-bit ARM is supported.

**Commit**
`docs: document YouTube downloads, licenses and 64-bit support`

## Final verification gate (no version bump/release)

1. Ensure the feature branch is pushed and GitHub Actions `CI` is green for both
   Android (`bash scripts/ci-android.sh`) and Server (`bash scripts/ci-server.sh`).
2. Trigger `nightly.yml` via workflow_dispatch (public repo, free minutes) and confirm
   the Android instrumented job passes, including `DownloadEngineSmokeTest`,
   `AudioConverterTest`, `DownloadUiTest`, `NavigationTest`, `MigrationTest`, and updated
   existing suites. Alternatively, with explicit approval and a pinned emulator:
   `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest`.
3. Manual on-device pass on an arm64 physical device with a debug APK: enter a public
   YouTube video and a public playlist; verify fetch/preview, In library chips, Select
   all/Deselect all, Show all; download all four formats with embed on/off (verify tags/
   cover with TagLib/reader and library UI); verify folder paths, metadata, artwork,
   Recent, Clear, cancel single/all, failed Retry (e.g., airplane mode), process-death
   resume, low-storage message, mini player visibility, all themes/glass off, and
   TalkBack labels; with a configured server verify Room 5→6 + server v2→v3 sync of
   `youtube_id` and a tag edit after download.
4. Confirm no live YouTube request is made by automated tests or CI; no version bump,
   signing, tag or release changes exist in the diff.

## Risks + rollback

| Risk | Mitigation / rollback |
| --- | --- |
| Chaquopy/Python wheels fail to resolve or build under AGP 9.5/CI. | Task 1.1 is an early CI de-risk before UI/data tasks; pins are explicit; if a native wheel is missing, replace that package with a pure-Python/pinned fallback task before proceeding. |
| quickjs-ng build or packaging fails on Android/x86_64. | Vendored source builds with NDK CMake for both ABIs and 16 KB alignment; fallback is isolating the build script output and keeping the engine interface so tests/UI still compile; smoke test catches breakage. |
| yt-dlp changes break YouTube extraction after release. | Pinned versions updated through app releases; extraction errors map to a clear Retry state; manual device pass; no runtime updates or unexpected network surface. |
| APK size or 64-bit-only drop affects users. | Size measured on CI; docs/release note the ABI change; no per-ABI duplicates; if size is excessive, reduce Python packages only after user approval. |
| FFmpegKit/quickjs licensing or 16 KB alignment issues. | LGPL/MIT notices and source links updated in NOTICE/licenses; keepDebugSymbols for libqjs.so; FFmpegKit AAR is 16 KB aligned; smoke/converter tests cover both ABIs. |
| Queue corruption/stuck foreground work or cancellation race. | Room states + in-flight reset + clean work dir at worker start; per-item registry; unit tests for cancel/retry/storage/prune; foreground notification cancel drives active+queued cleanup. |
| Sync `youtube_id` breaks older clients or conflicts. | Optional payload field; absent preserves server value; conflict UI ignores it; migration/server tests; forward-only schema docs. |
| Archive/rescan/merge loses source IDs. | Archive v3 round-trip test; rescan preserves rows by path/hash; merge/delete tests; hidden Tag editor. |

Rollback: revert the implementation commits (spec/plan/docs and code) and reinstall a
previous app/server build; Room v6, server schema v3 and archive v3 are forward-only,
so downgrades need clearing app data or restoring a pre-upgrade server archive. The
download queue/history is device-local and deleting it loses no library audio.

## Dependencies / ordering

Task 1.1 (engine build de-risk) → Task 1.2 (Room schema) and Task 1.3 (server schema)
→ Task 1.4 (sync/archive) → Task 2.1 (engine bridge) → Task 2.2 (importer) →
Task 2.3 (queue/worker) → Task 3.1 (UI) → Task 3.2 (navigation) → Task 4.1 (docs).
Task 1.3 is independent of 1.1/1.2 and may run in parallel with them; Task 2.2 depends
on 2.1's engine types and 1.2's schema; Task 3.2 depends on 3.1.

## Open questions

None. Every spec decision is recorded in the spec decision log; assumed decisions are
flagged there and here (D15, D29, D33, D43-D52, D54, D55).
