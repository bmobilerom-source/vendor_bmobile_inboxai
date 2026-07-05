#!/usr/bin/env bash
# Install BMobileInboxAi after build, run debug ingest smoke test.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../../../.." && pwd)"
APK="$ROOT/out/target/product/crosshatch/product/app/BMobileInboxAi/BMobileInboxAi.apk"

if [ ! -f "$APK" ]; then
  echo "APK not found. Build first:" >&2
  echo "  source build/envsetup.sh && breakfast crosshatch && m BMobileInboxAi -j\$(nproc)" >&2
  exit 1
fi

adb install -r "$APK"
adb shell settings put system bmobile_inboxai_enabled 1
adb shell settings put system bmobile_inboxai_diagnostics 1
adb shell am broadcast -a com.bmobile.inboxai.action.DEBUG_INGEST \
  -n com.bmobile.inboxai/.ingest.DebugIngestReceiver \
  --es title "Test Mum" \
  --es body "Pick up milk on the way home" \
  --es source notification
sleep 1
adb shell content query --uri content://com.bmobile.inboxai.status/status
adb shell content query --uri 'content://com.bmobile.inboxai.feed/messages?limit=3'
echo "OK — Inbox AI smoke test sent."
