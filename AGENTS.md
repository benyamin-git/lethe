# AGENTS.md

Instructions for coding agents working in this repository.

## What this is

Lethe is an offline-first Android music player plus an optional self-hosted sync
server, in one monorepo. The app is Kotlin and Jetpack Compose; the server is
Rust with Axum and SQLite.

- App ID: `dev.benyamin.lethe`
- Server image: `ghcr.io/benyamin-git/lethe-server`
- Server host port: `7412` (container port `8080`)
- Default branch: `main`

## Layout

```
app/            Android application (Kotlin, Compose, Room, Media3)
server/         Rust sync server (Axum, SQLx, SQLite)
third_party/    Vendored TagLib source
docs/           Spec, plan, architecture, server, release and license docs
scripts/        CI helper scripts
```

The design spec is `docs/superpowers/specs/2026-12-05-lethe-design.md`; the
implementation plan is `docs/superpowers/plans/2026-12-05-lethe.md`.

## Docs

- `docs/architecture.md` — app, playback, storage and sync structure
- `docs/server.md` — server configuration, TLS, tokens, backup and upgrades
- `docs/release.md` — signing keys, local release checks and CI publishing
- `docs/licenses.md` — complete third-party dependency and license inventory
- `docs/accessibility.md` — the accessibility floor and verification results
- `docs/screenshots/` — final Light/Dark/OLED reference screens

Keep README links and these files in sync when commands, ports, dependencies or
release assets change.

## Commands

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
cargo fmt --check --manifest-path server/Cargo.toml
cargo clippy --manifest-path server/Cargo.toml --all-targets -- -D warnings
cargo test --manifest-path server/Cargo.toml
actionlint .github/workflows/release.yml .github/workflows/server-image.yml
```

Instrumented tests need an emulator, and the target must be pinned so the LAN
TV is not touched:
`ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest`.
A full release check is `bash scripts/release.sh vX.Y.Z`; it needs the signing
variables from `docs/release.md` and is described there step by step.

Current signing: v0.1.3 uses the temporary test key documented in
`docs/release.md` (`CN=Lethe Test`). TODO before the next public release:
generate a permanent key, replace the four CI secrets and bump the version;
switching keys requires uninstalling the test-key build once.

## Conventions

- Kotlin: 4-space indent, Compose functions in PascalCase, immutable UI state,
  MVVM with repositories, no `TrackEntity` outside the data layer.
- Every user-visible string lives in `app/src/main/res/values/strings.xml`;
  never hard-code English in composables.
- Rust: `cargo fmt`, clippy with warnings denied, no `unwrap` in request paths.
- Android 17 (API 37) gates sockets to the local network behind the dangerous
  `ACCESS_LOCAL_NETWORK` permission. It is declared in the manifest and
  requested in `SyncSetupScreen` before Test, Save and Sync Now and from
  Settings → Permissions; without it any LAN server is unreachable, even over
  HTTPS, though the same URL loads in a browser. Internet and VPN/tailnet
  destinations are exempt.
- Reordering the queue while shuffle is on must move the existing media item
  through `MediaController.moveMediaItem` and update only its shuffle position;
  rebuilding the player queue restarts the current track.
- A user-started sync runs as a foreground WorkManager job and writes its phase
  and counters to the `sync` DataStore. A background worker must not reset a
  pass that is already running, and a running pass with no update for 30
  minutes is marked interrupted so the UI cannot stick on Syncing.
- Launcher and splash art are vector drawables. AAPT2 silently replaces an
  over-long `pathData` (tens of KB) with the literal `STRING_TOO_LARGE`, which
  only fails when the system loads the drawable, and lint does not catch it.
  Keep traced paths simplified (the current mark is about 8 KB) and leave the
  `res/*.xml` check in the release workflow alone.
- Conventional commits, one logical change per commit.
- Versions come from `gradle/libs.versions.toml` and `server/Cargo.toml`.
  Release artifacts carry the tag: `Lethe-vX.Y.Z.apk`,
  `ghcr.io/benyamin-git/lethe-server:vX.Y.Z`.

## Privacy rules

- No analytics, telemetry or crash-reporting SDK, ever.
- Never log tokens, authorization headers or request bodies.
- Sync is opt-in and points at a server the user chooses.
- App-data backup is a plain ZIP the user exports explicitly.

## Release naming

Every downloadable artifact includes the release version in its filename, using
the exact tag including the `v` prefix. The filename version matches the tag and
the app manifest version.
