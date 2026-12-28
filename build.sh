#!/usr/bin/env bash
# Offline ARM64 Hex debug build. Provision the local inputs separately.
set -eu
cd "$(dirname "$0")"
case "$*" in
    ""|--typing-only) ;;
    *) echo 'Usage: ./build.sh [--typing-only]' >&2; exit 2 ;;
esac
./check-local.sh "$@"
if git rev-parse --verify 3105439de60b543b0888216ed9c187b80a32c0ef^{commit} >/dev/null 2>&1; then
    export ORG_GRADLE_PROJECT_hexReleaseOffset=${ORG_GRADLE_PROJECT_hexReleaseOffset:-$(git rev-list --count --first-parent 3105439de60b543b0888216ed9c187b80a32c0ef..HEAD)}
    python3 tools/history.py "0.2.$((5 + ORG_GRADLE_PROJECT_hexReleaseOffset))"
fi
exec gradle --offline -Pandroid.builder.sdkDownload=false -p hex/android :app:assembleDebug
