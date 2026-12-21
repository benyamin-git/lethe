# Lethe

**Lethe** (*LEE-thee*) is a personal, offline-first music player for Android. Your
music lives on your device, plays without a network, and the optional sync server
is yours to host.

There is no account, no telemetry and no cloud you do not control.

## Features

- Offline playback of MP3, FLAC, M4A, OGG/Opus and WAV from an app-managed library
- Library views for songs, albums, artists, genres, folders, playlists,
  favourites and search
- Single-track and bulk metadata editing, plus an explicit "write tags to file"
- Full-screen reorderable queue and Now Playing as bottom-navigation tabs,
  with in-order and shuffle modes, a fit-to-height Now Playing page and the
  mini player on Queue and detail screens
- Listening analytics owned by you, with a five-page Year in Review
- Optional self-hosted sync: metadata, playlists, stats and full audio files
- On-device YouTube downloads: fetch a public video or whole playlist, pick
  tracks, choose MP3 320, M4A AAC 256, Opus 160 or Original, and optionally
  embed tags and cover art — no YouTube account or cookies
- Light, Dark and OLED themes with six accents, glass or solid surfaces, live
  theme previews, and an app or system font option

## Screenshots

| Home | Now Playing | Stats | Year in Review |
| --- | --- | --- | --- |
| ![Home](docs/screenshots/01-home-dark.png) | ![Now Playing](docs/screenshots/04-now-playing-dark.png) | ![Stats](docs/screenshots/08-stats-dark.png) | ![Year in Review](docs/screenshots/09-year-review-dark.png) |

All ten states in Light, Dark and OLED are under
[`docs/screenshots/`](docs/screenshots/), with the state-by-state index in
[`docs/screenshots/README.md`](docs/screenshots/README.md). The approved UI
decisions are in [`docs/mockups/decisions.md`](docs/mockups/decisions.md).

## Install

Download the latest signed universal APK from
[GitHub Releases](https://github.com/benyamin-git/lethe/releases) and open it on
your device. Android 10 (API 29) or newer is required. The APK supports 64-bit
devices only: `arm64-v8a` and `x86_64` (32-bit ARM is not included).

Release assets carry the version in the filename, for example
`Lethe-v0.4.1.apk`; each APK is published with a `.sha256` checksum and the
checksum also appears in the release notes. Older versions and prereleases are
on the releases page. Current builds are signed with the permanent release key
(`CN=Lethe Releases`). v0.1.0 to v0.1.3 used a temporary test key, so installing
v0.2.0 over one of those builds requires uninstalling it first. The release
process, including checksums and signing-key backup, is documented in
[`docs/release.md`](docs/release.md).

The app is distributed as an APK; it is not on Google Play or F-Droid.

## Server quick start

The sync server is optional. It runs as a Docker image and stores data in a
single volume.

```sh
docker run -d --name lethe-server \
  -p 7412:8080 \
  -v lethe-data:/data \
  ghcr.io/benyamin-git/lethe-server:latest
```

Then create a device token from inside the container and enter the server URL
and token in the app's sync settings:

```sh
docker exec lethe-server lethe-server token create --name "my phone"
```

Pin a release image with `ghcr.io/benyamin-git/lethe-server:vX.Y.Z`; the matching
tag is listed in each GitHub release. Configuration, backups and upgrades are
documented in [`docs/server.md`](docs/server.md). Server schema 3 and the app's
Room schema 6 (archive version 3) are forward-only: back up before upgrading and
follow [`docs/server.md`](docs/server.md#upgrades-and-downgrades) to upgrade or
roll back.

## Development

Requirements: JDK 21, Android SDK with API 37.2, NDK 28.2, CMake 3.22+
(for the QuickJS-ng build), Python 3.13 (Chaquopy builds the embedded Python
runtime, yt-dlp and pinned wheels), Rust 1.98 and Docker.

```sh
./gradlew :app:assembleDebug     # build the app
./gradlew :app:testDebugUnitTest # unit tests
./gradlew :app:lintDebug         # Android lint
cargo test --manifest-path server/Cargo.toml
```

`scripts/release.sh vX.Y.Z` runs lint, unit tests, the minified release build,
signature checks and the server image build. It needs the signing variables
listed in [`docs/release.md`](docs/release.md).

See [`AGENTS.md`](AGENTS.md) for the repository layout and conventions, and
[`docs/architecture.md`](docs/architecture.md) for how the app, playback,
storage and sync fit together.

## Your data

The library, playlists, listening history and settings are stored on the device.
The optional server keeps a copy so your devices can stay in sync. The app
contacts YouTube only when you choose to fetch or download a link; no YouTube
account, cookies or analytics are used. Nothing is sent to a Lethe server
unless you configure one, and the app contains no analytics or crash-reporting
SDK. App-data backup is a plain ZIP that you choose to export.

## License

MIT. See [`LICENSE`](LICENSE). Third-party notices and license texts are in
[`NOTICE`](NOTICE) and `third_party/`; the complete dependency inventory is in
[`docs/licenses.md`](docs/licenses.md).
