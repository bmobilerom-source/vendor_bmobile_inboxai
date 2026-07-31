#!/usr/bin/env bash
# Wrapper for Inbox AI 20-case production ADB suite.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="${1:-$ROOT/scripts/prod20_$(date +%Y%m%d_%H%M%S)}"
mkdir -p "$OUT"
exec python3 "$(dirname "$0")/adb_inboxai_production_20.py" "$OUT"
