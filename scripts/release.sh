#!/usr/bin/env bash
set -euo pipefail

usage() {
    cat <<'EOF'
Usage: scripts/release.sh vX.Y.Z [--allow-dirty] [--skip-image]

Builds lint, unit tests and the minified release APK, verifies the signature
and the supported native ABIs, stages dist/Lethe-vX.Y.Z.apk plus its SHA-256 file,
and checks the multi-architecture server image.

The script never tags or publishes. Set the release signing variables first:

  LETHE_KEYSTORE_BASE64 (or LETHE_KEYSTORE_FILE)
  LETHE_KEYSTORE_PASSWORD
  LETHE_KEY_ALIAS
  LETHE_KEY_PASSWORD

See docs/release.md for keystore creation and CI secrets.
EOF
}

version=""
allow_dirty=false
skip_image=false
for arg in "$@"; do
    case "$arg" in
        -h | --help)
            usage
            exit 0
            ;;
        --allow-dirty)
            allow_dirty=true
            ;;
        --skip-image)
            skip_image=true
            ;;
        v[0-9]*.[0-9]*.[0-9]*)
            version="${arg#v}"
            ;;
        *)
            echo "Unknown argument: $arg" >&2
            usage >&2
            exit 2
            ;;
    esac
done

if [ -z "$version" ]; then
    usage >&2
    exit 2
fi
if ! [[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+([-+][0-9A-Za-z.-]+)?$ ]]; then
    echo "Version must look like X.Y.Z or X.Y.Z-rc.1, got: $version" >&2
    exit 2
fi

cd "$(dirname "$0")/.."

if [ "$allow_dirty" = false ]; then
    dirty="$(git status --porcelain | grep -v '^?? dist/' || true)"
    if [ -n "$dirty" ]; then
        echo "The working tree has uncommitted changes; commit them or pass --allow-dirty." >&2
        exit 1
    fi
fi

manifest_version="$(awk -F'"' '/^appVersionName = "/ { print $2; exit }' gradle/libs.versions.toml)"
cargo_version="$(awk -F'"' '/^version = "/ { print $2; exit }' server/Cargo.toml)"
if [ "$version" != "$manifest_version" ]; then
    echo "Version ${version} does not match app versionName ${manifest_version}." >&2
    exit 1
fi
if [ "$version" != "$cargo_version" ]; then
    echo "Version ${version} does not match server Cargo.toml version ${cargo_version}." >&2
    exit 1
fi
if ! grep -q "^## \[${version}\]" CHANGELOG.md; then
    echo "CHANGELOG.md has no '## [${version}]' section." >&2
    exit 1
fi

if [ -z "${LETHE_KEYSTORE_BASE64:-}" ] && [ -z "${LETHE_KEYSTORE_FILE:-}" ]; then
    echo "Set LETHE_KEYSTORE_BASE64 or LETHE_KEYSTORE_FILE." >&2
    exit 1
fi
for name in LETHE_KEYSTORE_PASSWORD LETHE_KEY_ALIAS LETHE_KEY_PASSWORD; do
    if [ -z "${!name:-}" ]; then
        echo "Set ${name}." >&2
        exit 1
    fi
done

sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
apksigner="$(find "$sdk/build-tools" -maxdepth 2 -name apksigner -type f 2>/dev/null | sort -V | tail -1)"
if [ -z "$apksigner" ]; then
    echo "apksigner was not found under ${sdk}/build-tools." >&2
    exit 1
fi

echo "==> Lint, unit tests and release build"
./gradlew --no-daemon :app:lintDebug :app:testDebugUnitTest :app:assembleRelease

apk="app/build/outputs/apk/release/app-release.apk"
if [ ! -f "$apk" ]; then
    echo "Expected signed APK at ${apk}." >&2
    exit 1
fi

echo "==> Verify the signature"
certs="$("$apksigner" verify --print-certs "$apk")"
printf '%s\n' "$certs"
if grep -qi 'CN=Android Debug' <<<"$certs"; then
    echo "The APK is signed with the Android debug key." >&2
    exit 1
fi

echo "==> Verify the native ABIs"
listing="$(unzip -l "$apk")"
for abi in arm64-v8a x86_64; do
    for lib in libtaglib_jni.so libqjs.so; do
        if ! grep -q "lib/${abi}/${lib}" <<<"$listing"; then
            echo "Missing lib/${abi}/${lib}." >&2
            exit 1
        fi
    done
done

echo "==> Stage the release assets"
mkdir -p dist
staged="dist/Lethe-v${version}.apk"
cp "$apk" "$staged"
(cd dist && sha256sum "Lethe-v${version}.apk") > "${staged}.sha256"
checksum="$(cut -d' ' -f1 "${staged}.sha256")"

if [ "$skip_image" = false ]; then
    echo "==> Build the server image for linux/amd64 and linux/arm64"
    docker buildx build --platform linux/amd64,linux/arm64 --output type=cacheonly server
fi

cat <<EOF

Release checks passed for v${version}.
  APK:     $(pwd)/${staged}
  SHA-256: ${checksum}
  Image:   ghcr.io/benyamin-git/lethe-server:v${version}

Tagging and publishing are still manual:
  git tag -a v${version} -m "Lethe v${version}"
  git push origin v${version}
EOF
