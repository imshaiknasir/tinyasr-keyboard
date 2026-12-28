#!/usr/bin/env bash
# Offline ARM64 Hex debug build. Provision the local inputs separately.
set -eu
cd "$(dirname "$0")"
case "$*" in
    ""|--typing-only) ;;
    *) echo 'Usage: ./build.sh [--typing-only]' >&2; exit 2 ;;
esac
./check-local.sh "$@"
exec gradle --offline -Pandroid.builder.sdkDownload=false -p hex/android :app:assembleDebug
