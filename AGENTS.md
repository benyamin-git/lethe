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
docs/           Spec, plan, mockups and server documentation
scripts/        CI helper scripts
```

The design spec is `docs/superpowers/specs/2026-12-05-lethe-design.md`; the
implementation plan is `docs/superpowers/plans/2026-12-05-lethe.md`.

## Commands

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
cargo fmt --check --manifest-path server/Cargo.toml
cargo clippy --manifest-path server/Cargo.toml --all-targets -- -D warnings
cargo test --manifest-path server/Cargo.toml
```

Instrumented tests need an emulator: `./gradlew :app:connectedDebugAndroidTest`.

## Conventions

- Kotlin: 4-space indent, Compose functions in PascalCase, immutable UI state,
  MVVM with repositories, no `TrackEntity` outside the data layer.
- Every user-visible string lives in `app/src/main/res/values/strings.xml`;
  never hard-code English in composables.
- Rust: `cargo fmt`, clippy with warnings denied, no `unwrap` in request paths.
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
