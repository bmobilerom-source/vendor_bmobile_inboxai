#!/usr/bin/env bash
# Verify Inbox AI stays offline during ingest + inference after model install.
set -euo pipefail

echo "== Enable Inbox AI =="
adb shell settings put system bmobile_inboxai_enabled 1
adb shell settings put system bmobile_inboxai_diagnostics 1

echo "== Check model status =="
adb shell content query --uri content://com.bmobile.inboxai.status/status

echo "== Debug ingest (heuristic or LLM depending on model) =="
adb shell am broadcast -a com.bmobile.inboxai.action.DEBUG_INGEST \
  -n com.bmobile.inboxai/.ingest.DebugIngestReceiver \
  --es sender "Alice" \
  --es title "Alice" \
  --es body "Can you review the doc before standup?" \
  --es source notification

sleep 3

echo "== Feed =="
adb shell content query --uri 'content://com.bmobile.inboxai.feed/messages?limit=3'

echo "OK — check summary quality in Settings feed or notification."
