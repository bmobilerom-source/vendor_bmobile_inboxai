#!/usr/bin/env bash
# Verify Inbox AI is installed and reachable from Settings (BMobile settings menu).
#
# Usage:
#   vendor/bmobile/inboxai/scripts/adb_inboxai_settings_test.sh
#   vendor/bmobile/inboxai/scripts/adb_inboxai_settings_test.sh --smoke     # one quick ingest + feed
#   vendor/bmobile/inboxai/scripts/adb_inboxai_settings_test.sh --messages # full IN→OUT storage test
#   vendor/bmobile/inboxai/scripts/adb_inboxai_settings_test.sh --open      # launch Settings pages
#
# Requires: adb, unzip, connected device with updated Settings + BMobileInboxAi.
set -uo pipefail

ROOT="$(cd "$(dirname "$0")/../../../.." && pwd)"
SETTINGS_APK_DEVICE="/system_ext/priv-app/Settings/Settings.apk"
INBOX_APK_DEVICE="/product/app/BMobileInboxAi/BMobileInboxAi.apk"
TMP_DIR="${TMPDIR:-/tmp}/inboxai_settings_test_$$"
PULLED_SETTINGS="$TMP_DIR/Settings.apk"
RUN_SMOKE=0
RUN_OPEN=0
RUN_MESSAGES=0
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"

PASS=0
FAIL=0
WARN=0

log() { echo "[$(date +%H:%M:%S)] $*"; }

pass() {
  PASS=$((PASS + 1))
  echo "  PASS  $*"
}

fail() {
  FAIL=$((FAIL + 1))
  echo "  FAIL  $*" >&2
}

warn() {
  WARN=$((WARN + 1))
  echo "  WARN  $*"
}

adb_trim() {
  adb shell "$@" 2>/dev/null | tr -d '\r'
}

cleanup() {
  rm -rf "$TMP_DIR"
}
trap cleanup EXIT

usage() {
  sed -n '2,10p' "$0" | sed 's/^# \?//'
  exit 0
}

for arg in "$@"; do
  case "$arg" in
    --smoke) RUN_SMOKE=1 ;;
    --messages) RUN_MESSAGES=1 ;;
    --open) RUN_OPEN=1 ;;
    -h|--help) usage ;;
  esac
done

check_adb_device() {
  log "=== ADB device ==="
  if ! command -v adb >/dev/null 2>&1; then
    fail "adb not found in PATH"
    return
  fi
  adb wait-for-device
  local serial state
  serial=$(adb get-serialno 2>/dev/null | tr -d '\r')
  state=$(adb get-state 2>/dev/null | tr -d '\r')
  if [[ "$state" != "device" ]]; then
    fail "adb state=$state (expected device)"
    return
  fi
  pass "device connected serial=$serial"
  local build
  build=$(adb_trim getprop ro.build.display.id)
  log "  build: $build"
}

check_inbox_package() {
  log "=== BMobileInboxAi package ==="
  if adb_trim pm path com.bmobile.inboxai | grep -q 'package:'; then
    pass "com.bmobile.inboxai installed ($(adb_trim pm path com.bmobile.inboxai))"
  else
    fail "com.bmobile.inboxai not installed — build/flash BMobileInboxAi"
    return
  fi
  if adb shell "[ -f '$INBOX_APK_DEVICE' ] && echo yes" 2>/dev/null | tr -d '\r' | grep -q yes; then
    pass "product APK present at $INBOX_APK_DEVICE"
  else
    warn "product path missing ($INBOX_APK_DEVICE) — sideloaded install?"
  fi
}

check_status_provider() {
  log "=== Status content provider ==="
  local out
  out=$(adb shell content query --uri content://com.bmobile.inboxai.status/status 2>&1 | tr -d '\r')
  if echo "$out" | grep -q 'Row:'; then
    pass "status provider responds"
    log "  $out"
    if echo "$out" | grep -q 'model_ready=1'; then
      pass "inference model ready (model_ready=1)"
    else
      warn "model_ready=0 — selected tier may be missing; inference falls back if another model is installed"
    fi
  else
    fail "status provider query failed: $out"
  fi
}

apk_has_string() {
  local apk="$1"
  local needle="$2"
  strings "$apk" 2>/dev/null | grep -Fq "$needle"
}

pull_settings_apk() {
  mkdir -p "$TMP_DIR"
  if ! adb pull "$SETTINGS_APK_DEVICE" "$PULLED_SETTINGS" >/dev/null 2>&1; then
    fail "could not pull $SETTINGS_APK_DEVICE (root/remount not required — read should work)"
    return 1
  fi
  pass "pulled Settings APK from device"
  return 0
}

check_settings_integration() {
  log "=== Settings APK integration ==="
  if ! pull_settings_apk; then
    return
  fi

  if apk_has_string "$PULLED_SETTINGS" 'InboxAiSettingsFragment'; then
    pass "InboxAiSettingsFragment present in Settings APK"
  else
    fail "InboxAiSettingsFragment missing — rebuild Settings with Inbox AI commit"
  fi

  if apk_has_string "$PULLED_SETTINGS" 'InboxAiModelInstallReceiver'; then
    pass "InboxAiModelInstallReceiver present in Settings APK"
  else
    fail "InboxAiModelInstallReceiver missing — rebuild Settings"
  fi

  if apk_has_string "$PULLED_SETTINGS" 'inbox_ai_settings.xml'; then
    pass "inbox_ai_settings.xml bundled in Settings APK"
  else
    fail "inbox_ai_settings.xml missing from Settings APK"
  fi

  local bmobile_xml
  bmobile_xml=$(unzip -p "$PULLED_SETTINGS" res/xml/bmobile_settings.xml 2>/dev/null | tr -d '\0' || true)
  if [[ -z "$bmobile_xml" ]]; then
    fail "could not read res/xml/bmobile_settings.xml from Settings APK"
    return
  fi

  if echo "$bmobile_xml" | grep -q 'inbox_ai_settings'; then
    pass "BMobile settings menu key inbox_ai_settings present"
  else
    fail "BMobile settings menu missing inbox_ai_settings — rebuild Settings after menu wiring fix"
  fi

  if echo "$bmobile_xml" | grep -q 'InboxAiSettingsFragment'; then
    pass "bmobile_settings.xml links InboxAiSettingsFragment"
  else
    fail "bmobile_settings.xml does not reference InboxAiSettingsFragment"
  fi

  if echo "$bmobile_xml" | grep -q 'InboxAiPreferenceController'; then
    pass "bmobile_settings.xml uses InboxAiPreferenceController (hide when app missing)"
  else
    warn "InboxAiPreferenceController not referenced in bmobile_settings.xml"
  fi
}

check_device_permissions() {
  log "=== Device permissions (Inbox AI app) ==="
  if bash "$SCRIPT_DIR/adb_inboxai_permissions_test.sh"; then
    pass "all core permissions granted"
  else
    warn "missing permissions — use Settings → Access & permissions (always tappable)"
  fi
}

check_settings_receiver_live() {
  log "=== Live Settings receiver registration ==="
  local dump
  dump=$(adb shell dumpsys package com.android.settings 2>/dev/null | tr -d '\r')
  if echo "$dump" | grep -q 'InboxAiModelInstallReceiver'; then
    pass "InboxAiModelInstallReceiver registered in running Settings package"
  else
    warn "InboxAiModelInstallReceiver not visible in dumpsys (may still be present in APK dex)"
  fi
  if echo "$dump" | grep -qi 'MODEL_DOWNLOAD_COMPLETE'; then
    pass "MODEL_DOWNLOAD_COMPLETE intent filter registered"
  else
    warn "MODEL_DOWNLOAD_COMPLETE not visible in dumpsys package com.android.settings"
  fi
}

open_settings_fragment() {
  local fragment="$1"
  adb shell am start -W -n com.android.settings/.Settings \
    -e :settings:show_fragment "$fragment" >/dev/null 2>&1 || true
  sleep 1
}

check_open_pages() {
  log "=== Launch Settings pages (manual visual check) ==="
  open_settings_fragment "com.bmobile.fragments.BMobileSettingsFragment"
  pass "sent BMobileSettingsFragment launch intent — confirm Inbox AI row on device"
  open_settings_fragment "com.bmobile.fragments.InboxAiSettingsFragment"
  pass "sent InboxAiSettingsFragment launch intent — confirm Inbox AI page opens"
  warn "fragment launch may be blocked from adb shell on some builds; use UI if blank"
}

run_smoke_ingest() {
  log "=== Smoke ingest (optional) ==="
  adb shell settings put system bmobile_inboxai_enabled 1 >/dev/null 2>&1 || true
  adb shell settings put system bmobile_inboxai_diagnostics 1 >/dev/null 2>&1 || true
  adb shell am broadcast -a com.bmobile.inboxai.action.DEBUG_INGEST \
    -n com.bmobile.inboxai/.ingest.DebugIngestReceiver \
    --es title "ADB Test" \
    --es body "Inbox AI settings test message" \
    --es source notification >/dev/null 2>&1 || true
  sleep 2
  local feed
  feed=$(adb shell content query --uri 'content://com.bmobile.inboxai.feed/messages?limit=3' 2>&1 | tr -d '\r')
  if echo "$feed" | grep -q 'Row:'; then
    pass "debug ingest wrote feed rows"
    log "  $feed"
  else
    warn "feed empty after debug ingest — enable Inbox AI + grant notification access in UI"
    log "  $feed"
  fi
}

print_summary() {
  log "=== Summary ==="
  echo "  PASS=$PASS  FAIL=$FAIL  WARN=$WARN"
  if [[ "$FAIL" -eq 0 ]]; then
    echo
    echo "Inbox AI Settings integration looks OK on device."
    echo "Manual check: Settings → BMobile settings → Inbox AI"
    if [[ "$RUN_OPEN" -eq 0 && "$RUN_SMOKE" -eq 0 && "$RUN_MESSAGES" -eq 0 ]]; then
      echo "Tip: --open (launch pages) | --smoke (one message) | --messages (full IN→OUT test)"
    fi
    exit 0
  fi
  echo
  echo "Some checks failed. Typical fixes:"
  echo "  m Settings BMobileInboxAi -j\$(nproc)"
  echo "  flash/install updated Settings APK and product BMobileInboxAi"
  exit 1
}

main() {
  log "Inbox AI Settings adb test"
  check_adb_device
  check_inbox_package
  check_status_provider
  check_settings_integration
  check_device_permissions
  check_settings_receiver_live
  if [[ "$RUN_OPEN" -eq 1 ]]; then
    check_open_pages
  fi
  if [[ "$RUN_SMOKE" -eq 1 ]]; then
    run_smoke_ingest
  fi
  if [[ "$RUN_MESSAGES" -eq 1 ]]; then
    log "=== Delegating to messages test ==="
    bash "$SCRIPT_DIR/adb_inboxai_messages_test.sh"
    exit $?
  fi
  print_summary
}

main "$@"
