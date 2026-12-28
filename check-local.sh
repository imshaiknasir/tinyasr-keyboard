#!/usr/bin/env bash
# Offline preflight only. No build, install or network access.
for arg in "$@"; do
    if [ "$arg" = --prepare ]; then echo "Run tools/inputs.py directly for --prepare" >&2; exit 2; fi
done
set -eu
cd "$(dirname "$0")"
python="${PYTHON:-python3}"
"$python" -B tools/privacy.py
"$python" -B tools/inputs.py "$@"
