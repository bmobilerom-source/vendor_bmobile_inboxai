#!/usr/bin/env bash
# Verify and optionally grant Inbox AI permissions (notification, SMS, overlay).
#
# Usage:
#   vendor/bmobile/inboxai/scripts/adb_inboxai_permissions_test.sh
#   vendor/bmobile/inboxai/scripts/adb_inboxai_permissions_test.sh --grant
#
set -uo pipefail

PKG=com.bmobile.inboxai
NLS="${PKG}/com.bmobile.inboxai.ingest.MessageNotificationListenerService"
GRANT=0
PASS=0
FAIL=0

log() { echo "[$(date +%H:%M:%S)] $*"; }
pass() { PASS=$((PASS + 1)); echo "  PASS  $*"; }
fail() { FAIL=$((FAIL + 1)); echo "  FAIL  $*" >&2; }

adb_trim() { adb shell "$@" 2>/dev/null | tr -d '\r'; }

[[ "${1:-}" == "--grant" ]] && GRANT=1

has_notification_listener() {
  local flat
  flat=$(adb_trim settings get secure enabled_notification_listeners)
  echo "$flat" | grep -Fq "$NLS"
}

has_sms() {
  adb shell dumpsys package "$PKG" 2>/dev/null | tr -d '\r' \
    | grep -q 'android.permission.READ_SMS: granted=true'
}

has_overlay() {
  adb_trim appops get "$PKG" SYSTEM_ALERT_WINDOW | grep -q 'allow'
}

grant_all() {
  log "Granting permissions via adb (userdebug)..."
  adb shell cmd notification allow_listener "$NLS" >/dev/null 2>&1 || true
  adb shell pm grant "$PKG" android.permission.READ_SMS >/dev/null 2>&1 || true
  adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1 || true
  sleep 1
}

log "=== Inbox AI permissions ==="
adb wait-for-device

if [[ "$GRANT" -eq 1 ]]; then
  grant_all
fi

if has_notification_listener; then
  pass "notification listener enabled"
else
  fail "notification listener OFF — Settings → Access & permissions → Notification access"
fi

if has_sms; then
  pass "READ_SMS granted"
else
  fail "READ_SMS not granted — Settings → Access & permissions → SMS permission"
fi

if has_overlay; then
  pass "SYSTEM_ALERT_WINDOW allowed"
else
  fail "overlay not allowed — Settings → Access & permissions → Display over other apps"
fi

log "=== Summary ==="
echo "  PASS=$PASS  FAIL=$FAIL"
if [[ "$FAIL" -eq 0 ]]; then
  echo "All Inbox AI permissions OK."
  exit 0
fi
echo "Grant in UI or run: $0 --grant"
exit 1
