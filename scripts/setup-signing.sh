#!/usr/bin/env bash
set -euo pipefail

usage() {
    cat <<'EOF'
Usage: scripts/setup-signing.sh [--keystore PATH] [--alias ALIAS]
                                [--force | --reuse] [--skip-secrets]

Creates the permanent Lethe release keystore and stores the four GitHub
Actions signing secrets. The password is read without echo.

Options:
  --keystore PATH   where to write the PKCS#12 keystore
                    (default: lethe-release.keystore in the repo root)
  --alias ALIAS     key alias inside the keystore (default: lethe)
  --force           overwrite an existing keystore
  --reuse           keep an existing keystore and only re-upload the secrets
  --skip-secrets    create the keystore without touching GitHub

PKCS#12 uses one password for the store and the key, so both secrets receive
the same value. Set LETHE_KEYSTORE_PASSWORD to run without prompts.

Back up the keystore and the password offline before you publish. Losing them
means every future update needs a fresh install.
EOF
}

die() {
    echo "$*" >&2
    exit 1
}

keystore="lethe-release.keystore"
keystore_given=false
alias_name="lethe"
force=false
reuse=false
skip_secrets=false
repo_root="$(cd "$(dirname "$0")/.." && pwd)"

while [ $# -gt 0 ]; do
    case "$1" in
        -h | --help)
            usage
            exit 0
            ;;
        --keystore)
            [ $# -ge 2 ] || die "--keystore needs a path"
            keystore="$2"
            keystore_given=true
            shift 2
            ;;
        --alias)
            [ $# -ge 2 ] || die "--alias needs a name"
            alias_name="$2"
            shift 2
            ;;
        --force)
            force=true
            shift
            ;;
        --reuse)
            reuse=true
            shift
            ;;
        --skip-secrets)
            skip_secrets=true
            shift
            ;;
        *)
            echo "Unknown argument: $1" >&2
            usage >&2
            exit 2
            ;;
    esac
done

if [ "$force" = true ] && [ "$reuse" = true ]; then
    die "--force and --reuse cannot be combined."
fi

# The default keystore lives in the repository root whatever the current
# directory is; an explicit relative --keystore is relative to the caller.
if [ "$keystore_given" = true ]; then
    case "$keystore" in
        /*) ;;
        *) keystore="$(pwd)/${keystore}" ;;
    esac
else
    keystore="${repo_root}/lethe-release.keystore"
fi

cd "$repo_root"

if ! [[ "$alias_name" =~ ^[A-Za-z0-9._-]+$ ]]; then
    die "Alias must contain only letters, digits, dots, dashes or underscores."
fi

command -v keytool >/dev/null || die "keytool is not on PATH; install a JDK first."

if [ "$reuse" = true ] && [ ! -f "$keystore" ]; then
    die "$keystore does not exist; omit --reuse to create it."
fi
if [ -e "$keystore" ] && [ "$force" = false ] && [ "$reuse" = false ]; then
    die "$keystore already exists. Pass --reuse to re-upload its secrets or --force to replace it."
fi

password="${LETHE_KEYSTORE_PASSWORD:-}"
if [ -z "$password" ]; then
    [ -t 0 ] || die "No terminal for the password prompt; set LETHE_KEYSTORE_PASSWORD."
    read -rsp 'Release keystore password: ' password
    echo
    read -rsp 'Repeat password: ' confirm
    echo
    [ "$password" = "$confirm" ] || die "Passwords do not match."
fi
if [ "${#password}" -lt 16 ]; then
    die "Use at least 16 characters; the generated release key is expected to be long and random."
fi
case "$password" in
    *[[:space:]]* | *$'\n'*)
        die "The password must not contain whitespace."
        ;;
esac
export LETHE_KEYSTORE_PASSWORD="$password"
export LETHE_KEY_PASSWORD="$password"

if [ "$reuse" = false ]; then
    echo "==> Creating $keystore (alias $alias_name)"
    if [ "$force" = true ]; then
        rm -f "$keystore"
    fi
    mkdir -p "$(dirname "$keystore")"
    (
        umask 077
        keytool -genkeypair -v \
            -keystore "$keystore" \
            -storetype PKCS12 \
            -alias "$alias_name" \
            -keyalg RSA -keysize 4096 -validity 10000 \
            -dname "CN=Lethe Releases, O=Lethe, C=US" \
            -storepass:env LETHE_KEYSTORE_PASSWORD \
            -keypass:env LETHE_KEY_PASSWORD
    )
fi
chmod 600 "$keystore"

echo "==> Verifying the keystore"
keytool -list -keystore "$keystore" -storepass:env LETHE_KEYSTORE_PASSWORD

if [ "$skip_secrets" = false ]; then
    command -v gh >/dev/null || die "gh is not on PATH; install the GitHub CLI."
    gh auth status >/dev/null 2>&1 || die "gh is not authenticated; run gh auth login."

    echo "==> Storing the GitHub Actions signing secrets"
    upload_secrets() {
        base64 <"$keystore" | tr -d '\n' | gh secret set LETHE_KEYSTORE_BASE64
        printf '%s' "$password" | gh secret set LETHE_KEYSTORE_PASSWORD
        printf '%s' "$alias_name" | gh secret set LETHE_KEY_ALIAS
        printf '%s' "$password" | gh secret set LETHE_KEY_PASSWORD
    }
    if ! upload_secrets; then
        die "Uploading the secrets failed; the keystore and some secrets may disagree. Re-run with --reuse once gh works."
    fi
    echo "Secrets updated: LETHE_KEYSTORE_BASE64, LETHE_KEYSTORE_PASSWORD, LETHE_KEY_ALIAS, LETHE_KEY_PASSWORD"
fi

cat <<EOF

Keystore: $keystore
Alias:    $alias_name

Back it up now:
  - copy the keystore to an offline medium
  - store the password in a password manager; it unlocks both the store and
    the key (PKCS#12 has one password)

Local release check in this shell:
  export LETHE_KEYSTORE_FILE="$keystore"
  export LETHE_KEY_ALIAS="$alias_name"
  read -rsp 'Keystore password: ' LETHE_KEYSTORE_PASSWORD; export LETHE_KEYSTORE_PASSWORD
  export LETHE_KEY_PASSWORD="\$LETHE_KEYSTORE_PASSWORD"
  "$repo_root/scripts/release.sh" vX.Y.Z
EOF
