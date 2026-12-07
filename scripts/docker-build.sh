#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."

image="${LETHE_IMAGE:-ghcr.io/benyamin-git/lethe-server}"
tag="${1:-test}"

docker build --tag "${image}:${tag}" server
