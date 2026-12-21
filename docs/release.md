# Releasing Lethe

A release has one version across the app, the server, the changelog and the Git
tag. The tag is `vX.Y.Z`, and every downloadable asset carries it:

- `Lethe-vX.Y.Z.apk` — signed universal APK (arm64-v8a, x86_64). The Android
  build needs Python 3.13 on the build machine for Chaquopy (Python runtime and
  pinned wheels), CMake 3.22+ on PATH for QuickJS-ng
  (`scripts/build-quickjs-android.sh`) with the Android NDK, and packages the
  pinned on-device engine stack: Python 3.13 runtime, yt-dlp/yt-dlp-ejs and the
  pinned Python wheels, `dev.ffmpegkit-maintained:ffmpeg-kit-audio:8.1.7`, and
  the per-ABI `libqjs.so`. The AAR and Chaquopy/QJS licenses are listed in
  `NOTICE` and `docs/licenses.md`.
- `Lethe-vX.Y.Z.apk.sha256` — checksum produced locally by the release script
- `ghcr.io/benyamin-git/lethe-server:vX.Y.Z` — multi-arch server image

A tag whose version contains a hyphen (`vX.Y.Z-rc.1`) is published as a
prerelease and does not move the server image's `latest` tag.

## Current signing status

v0.2.0 is the first release signed with the permanent key
(`CN=Lethe Releases, O=Lethe, C=US`), and v0.2.1 and later use the same key.
v0.1.0 to v0.1.3 used the temporary
`CN=Lethe Test` key, so Android treats v0.2.0 as a different app: installing it
over a test-key build requires uninstalling first, which also removes the
app-managed library and its database unless they are exported or synced first.

Keep `lethe-release.keystore` and its password in a password manager and on an
offline medium. If the key is lost, existing users must uninstall the app before
they can install an update, and their local library data is removed with it.

## One-time signing setup

Run the interactive setup script. It creates a 4096-bit RSA PKCS#12 keystore,
prints the backup reminder and stores the four GitHub Actions secrets:

```sh
scripts/setup-signing.sh
```

The script reads the password twice without echoing it. `--keystore PATH`
writes the file elsewhere, `--reuse` re-uploads the secrets from an existing
keystore, and `--skip-secrets` creates the file without touching GitHub.

PKCS#12 uses a single password for the store and the key, so
`LETHE_KEYSTORE_PASSWORD` and `LETHE_KEY_PASSWORD` hold the same value. Keep
`lethe-release.keystore` out of the repository; it is covered by the
`*.keystore` and `*.jks` ignore rules.

The same keystore by hand:

```sh
keytool -genkeypair -v \
  -keystore lethe-release.keystore \
  -storetype PKCS12 \
  -alias lethe \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=Lethe Releases, O=Lethe, C=US"
```

### GitHub Actions secrets

The script sets the four repository secrets. To set or inspect them by hand,
use **Settings → Secrets and variables → Actions** (or the `gh` CLI):

```sh
base64 -w0 lethe-release.keystore | gh secret set LETHE_KEYSTORE_BASE64
gh secret set LETHE_KEYSTORE_PASSWORD   # enter the store password
gh secret set LETHE_KEY_ALIAS --body lethe
gh secret set LETHE_KEY_PASSWORD        # enter the key password
```

`LETHE_KEYSTORE_BASE64` is the whole keystore, base64-encoded without line
breaks. On macOS, `base64 -i lethe-release.keystore` also works; the Gradle
build accepts wrapped base64. The workflow decodes it in the Gradle build; the
decoded file lives under `app/build/keystore/` and is never uploaded.

## Local release check

Run the checks on the commit that will be tagged:

```sh
export LETHE_KEYSTORE_BASE64="$(base64 -w0 lethe-release.keystore)"
read -rsp 'Keystore password: ' LETHE_KEYSTORE_PASSWORD; export LETHE_KEYSTORE_PASSWORD
export LETHE_KEY_ALIAS=lethe
read -rsp 'Key password: ' LETHE_KEY_PASSWORD; export LETHE_KEY_PASSWORD
scripts/release.sh v0.4.1
```

The script:

1. Checks that the version matches `appVersionName` in
   `gradle/libs.versions.toml`, the server `Cargo.toml` and a `CHANGELOG.md`
   section.
2. Runs lint, unit tests and `:app:assembleRelease`.
3. Verifies the APK certificate and that both TagLib and QuickJS native
   libraries are present for `arm64-v8a` and `x86_64` (`lib/<abi>/libtaglib_jni.so`
   and `lib/<abi>/libqjs.so`).
4. Writes `dist/Lethe-v0.4.1.apk` and its `.sha256` file.
5. Builds the server image for `linux/amd64` and `linux/arm64`.

Pass `--skip-image` to skip the multi-arch Docker build and `--allow-dirty`
only while testing the script itself.

## Publishing a release

1. Bump the versions and add the changelog section on `main` (see
   `docs/superpowers/plans/2026-12-05-lethe.md`, Task 7.5).
2. Capture fresh reference screenshots for Home, Now Playing, Queue and
   Favourites, and update `docs/screenshots/` if the UI changed.
3. Run the local release check.
4. Tag and push:

   ```sh
   git tag -a v0.4.1 -m "Lethe v0.4.1"
   git push origin v0.4.1
   ```

The tag starts `.github/workflows/release.yml`:

- `prepare` reads the version from the tag and rejects a stable tag that does
  not match `appVersionName`.
- `android` builds the minified APK, verifies that it is not debug-signed,
  that both supported ABIs (`arm64-v8a`, `x86_64`) contain `libtaglib_jni.so`
  and `libqjs.so`, and that no resource was replaced by AAPT2's
  `STRING_TOO_LARGE` (an over-long vector path), then stages
  `Lethe-vX.Y.Z.apk`.
- `server` calls `.github/workflows/server-image.yml` to build and push the
  multi-arch image. A stable release also moves `latest`.
- `release` creates the GitHub Release with the changelog section, the APK and
  the SHA-256 checksum in the notes. The image is referenced by tag.

The release is created as a draft only after both builds succeed. Review the
draft, its notes and the attached APK, then publish it from the releases page
when it is ready. Re-running the workflow for the same tag updates the draft and
overwrites its assets; it never publishes it.

## Dry run

Use a test tag before the first real release:

```sh
git tag v0.0.0-test
git push origin v0.0.0-test
```

The workflow treats it as a prerelease: it skips the manifest version equality
check, publishes `Lethe-v0.0.0-test.apk`, pushes
`ghcr.io/benyamin-git/lethe-server:v0.0.0-test`, and creates a prerelease.
Inspect the release, the APK certificate and the image manifest. Then delete
the test release and tag:

```sh
gh release delete v0.0.0-test --yes --cleanup-tag
```

You can also run the workflow manually from **Actions → Release → Run
workflow** and choose the test tag as the ref. The same signing secrets are
required, so a dry run needs the real keystore secrets.

## Failure recovery

- If a job fails before `release`, fix the cause and re-run the workflow from
  the Actions page. The image build is cached by BuildKit.
- If the GitHub Release was created but the asset is wrong, fix and re-run; the
  existing release and asset are updated.
- A pushed tag is never reused for different content. Bump the patch version
  and tag again.
- To publish by hand when CI is unavailable, run `scripts/release.sh`, create
  the release in the GitHub UI, upload `dist/Lethe-vX.Y.Z.apk`, and build the
  image with `docker buildx build --push --platform linux/amd64,linux/arm64
  --tag ghcr.io/benyamin-git/lethe-server:vX.Y.Z server`.

## Server upgrades

Database migrations are forward-only. Release notes tell users to back up
before pulling a new image and to restore the pre-upgrade archive into a fresh
volume if they need to roll back. See
[`docs/server.md`](server.md#backup-and-restore).
