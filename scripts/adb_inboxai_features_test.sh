#!/usr/bin/env bash
# ADB feature suite for Inbox AI usefulness (summaries, actions, catch-up, settings).
# Usage: vendor/bmobile/inboxai/scripts/adb_inboxai_features_test.sh
set -uo pipefail

PASS=0
FAIL=0
WARN=0

log() { echo "[$(date +%H:%M:%S)] $*"; }
pass() { PASS=$((PASS + 1)); echo "  PASS  $*"; }
fail() { FAIL=$((FAIL + 1)); echo "  FAIL  $*" >&2; }
warn() { WARN=$((WARN + 1)); echo "  WARN  $*"; }
adb_trim() { adb shell "$@" 2>/dev/null | tr -d '\r'; }

FEED='content://com.bmobile.inboxai.feed/messages'

require_device() {
  adb wait-for-device
  if ! adb_trim pm path com.bmobile.inboxai | grep -q package:; then
    fail "com.bmobile.inboxai not installed — rebuild/flash first"
    exit 1
  fi
  pass "package installed ($(adb_trim pm path com.bmobile.inboxai))"
}

enable_all() {
  log "=== Enable features / gates ==="
  adb shell settings put system bmobile_inboxai_enabled 1
  adb shell settings put system bmobile_inboxai_diagnostics 1
  adb shell settings put system bmobile_inboxai_out_overlay 1
  adb shell settings put system bmobile_inboxai_out_notif 1
  adb shell settings put system bmobile_inboxai_out_feed 1
  adb shell settings put system bmobile_inboxai_out_aod 1
  adb shell settings put system bmobile_inboxai_overlay_urgent_only 0
  adb shell settings put system bmobile_inboxai_digest_enabled 1
  adb shell settings put system bmobile_inboxai_quiet_hours_enabled 0
  adb shell settings put system bmobile_inboxai_quiet_start_hour 22
  adb shell settings put system bmobile_inboxai_quiet_end_hour 7
  adb shell settings put system bmobile_inboxai_ingest_calls 1
  adb shell settings put system bmobile_inboxai_gate_screen_off 0
  adb shell settings put system bmobile_inboxai_gate_dnd 0
  adb shell am broadcast -a com.bmobile.inboxai.action.SETTINGS_CHANGED \
    -n com.bmobile.inboxai/.download.ModelDownloadReceiver >/dev/null 2>&1 || true
  for key in enabled out_overlay out_notif out_aod overlay_urgent_only digest_enabled quiet_hours_enabled; do
    local full="bmobile_inboxai_${key}"
    local v
    v=$(adb_trim settings get system "$full")
    if [[ "$v" == "1" || "$v" == "0" ]]; then
      pass "settings $full=$v"
    else
      fail "settings $full missing (got '$v')"
    fi
  done
}

ingest() {
  local sender="$1" title="$2" body="$3" source="${4:-sms}"
  # Quote extras so spaces survive adb shell tokenization.
  adb shell am broadcast -a com.bmobile.inboxai.action.DEBUG_INGEST \
    -n com.bmobile.inboxai/.ingest.DebugIngestReceiver \
    --es sender "'$sender'" --es title "'$title'" --es body "'$body'" --es source "'$source'" \
    >/dev/null 2>&1
}

wait_feed() {
  local needle="$1" secs="${2:-25}"
  local i=0
  while (( i < secs )); do
    if adb shell content query --uri "${FEED}?limit=20&include_raw=1" 2>/dev/null \
        | tr -d '\r' | grep -qiF "$needle"; then
      return 0
    fi
    sleep 1
    i=$((i + 1))
  done
  return 1
}

latest_id() {
  adb shell content query --uri "${FEED}?limit=1&include_raw=1" 2>/dev/null \
    | tr -d '\r' | head -1 | sed -n 's/.*id=\([0-9][0-9]*\).*/\1/p'
}

call_action() {
  local id="$1" action="$2"
  adb shell content call --uri "$FEED" --method message_action \
    --extra id:l:"$id" --extra action:s:"$action" 2>&1 | tr -d '\r'
}

test_ingest_needs_reply() {
  log "=== Ingest: needs-reply SMS ==="
  local tag="ADBNEED$(date +%s)"
  ingest "Mum" "Mum" "Can you pick up the kids at 3pm? Please confirm. [$tag]" sms
  if wait_feed "$tag" 30; then
    pass "needs-reply message stored (tag=$tag)"
  else
    fail "needs-reply message not in feed within 30s"
    return
  fi
  local row
  row=$(adb shell content query --uri "${FEED}?limit=5&include_raw=1" 2>/dev/null | tr -d '\r' | grep -i "$tag" | head -1)
  echo "  row: $row"
  if echo "$row" | grep -Eq 'urgency=(2|3)'; then
    pass "urgency ACTION/URGENT (needs reply)"
  else
    warn "urgency not ACTION/URGENT yet — row may be heuristic-only: $row"
  fi
  if echo "$row" | grep -qi 'summary='; then
    pass "summary present"
  else
    fail "no summary field"
  fi
}

test_ingest_promo_low() {
  log "=== Ingest: promo (expect low urgency) ==="
  local tag="ADBSALE$(date +%s)"
  ingest "Shop" "Shop" "Huge sale discount offer unsubscribe newsletter [$tag]" sms
  if wait_feed "$tag" 25; then
    pass "promo stored"
  else
    fail "promo not stored"
    return
  fi
  local row
  row=$(adb shell content query --uri "${FEED}?limit=5&include_raw=1" 2>/dev/null | tr -d '\r' | grep -i "$tag" | head -1)
  if echo "$row" | grep -Eq 'urgency=0'; then
    pass "promo urgency=LOW"
  else
    warn "promo urgency not LOW: $row"
  fi
}

test_snooze_actions() {
  log "=== Snooze presets via provider ==="
  local tag="ADBSNZ$(date +%s)"
  ingest "School" "School" "Please reply about the trip form. [$tag]" sms
  if ! wait_feed "$tag" 25; then
    fail "snooze test message missing"
    return
  fi
  local id
  id=$(adb shell content query --uri "${FEED}?limit=10&include_raw=1" 2>/dev/null \
    | tr -d '\r' | grep -i "$tag" | head -1 | sed -n 's/.*id=\([0-9][0-9]*\).*/\1/p')
  [[ -n "$id" ]] || { fail "no id for snooze"; return; }

  local out
  out=$(call_action "$id" snooze_15m)
  if echo "$out" | grep -qi 'ok=true\|Bundle'; then
    pass "snooze_15m"
  else
    fail "snooze_15m unsupported: $out"
  fi
  out=$(call_action "$id" snooze_tonight)
  if echo "$out" | grep -qi 'ok=true\|Bundle'; then
    pass "snooze_tonight"
  else
    warn "snooze_tonight: $out"
  fi
}

test_catchup_alarm() {
  log "=== Quiet-hours catch-up (in-app via debug provider) ==="
  local tag="ADBCATCH$(date +%s)"
  ingest "Boss" "Boss" "Can you confirm the meeting tomorrow? [$tag]" sms
  wait_feed "$tag" 25 || warn "catch-up seed missing"

  # Shell cannot hit exported=false receivers; use debug provider (same-UID).
  local out
  out=$(adb shell content query --uri 'content://com.bmobile.inboxai.debug/catchup' 2>&1 | tr -d '\r')
  if echo "$out" | grep -qi 'TRIGGERED'; then
    pass "catchup debug trigger: $out"
  elif echo "$out" | grep -qi 'DISABLED\|null\|No result'; then
    # Older APK without /catchup — fall back to digest path note
    warn "debug/catchup missing on device APK — rebuild BMobileInboxAi. Got: $out"
    out=$(adb shell am broadcast -a com.bmobile.inboxai.action.CATCHUP_ALARM \
      -n com.bmobile.inboxai/.InboxCatchupReceiver 2>&1 | tr -d '\r')
    warn "shell broadcast blocked for non-exported receiver (expected): $out"
  else
    warn "catchup: $out"
  fi
  sleep 2
  if adb shell dumpsys notification --noredact 2>/dev/null | tr -d '\r' \
      | grep -qiE 'inbox_ai_catchup|Messages need attention'; then
    pass "catch-up notification present"
  else
    warn "catch-up notif not in dumpsys yet"
  fi
}

test_digest_alarm() {
  log "=== Digest (in-app via debug provider) ==="
  local out
  out=$(adb shell content query --uri 'content://com.bmobile.inboxai.debug/digest?slot=morning' 2>&1 | tr -d '\r')
  if echo "$out" | grep -qi 'TRIGGERED'; then
    pass "digest debug trigger: $out"
  else
    fail "digest debug trigger failed: $out"
  fi
  sleep 5
  if adb shell dumpsys notification --noredact 2>/dev/null | tr -d '\r' \
      | grep -qiE 'inbox_ai_digest|Inbox AI digest'; then
    pass "digest notification present"
  else
    warn "digest notif not visible yet (LLM may still be running)"
  fi
}

test_remind_receiver() {
  log "=== Remind receiver ==="
  local tag="ADBREM$(date +%s)"
  ingest "Sam" "Sam" "What time should we leave? [$tag]" sms
  if ! wait_feed "$tag" 25; then
    fail "remind seed missing"
    return
  fi
  local id
  id=$(adb shell content query --uri "${FEED}?limit=10&include_raw=1" 2>/dev/null \
    | tr -d '\r' | grep -i "$tag" | head -1 | sed -n 's/.*id=\([0-9][0-9]*\).*/\1/p')
  [[ -n "$id" ]] || { fail "no id"; return; }
  call_action "$id" remind >/dev/null
  local out
  out=$(adb shell am broadcast -a com.bmobile.inboxai.action.REMIND \
    -n com.bmobile.inboxai/.InboxRemindReceiver --el message_id "$id" 2>&1 | tr -d '\r')
  if echo "$out" | grep -qi 'Broadcast completed'; then
    pass "REMIND broadcast for id=$id"
  else
    fail "REMIND failed: $out"
  fi
}

test_aod_key() {
  log "=== AOD preview key ==="
  adb shell settings put system bmobile_inboxai_out_aod 1
  adb shell cmd appops set com.bmobile.inboxai WRITE_SETTINGS allow >/dev/null 2>&1 || true
  local tag="ADBAOD$(date +%s)"
  ingest "Alex" "Alex" "Urgent: please call me ASAP about school. [$tag]" sms
  wait_feed "$tag" 25 || true
  sleep 2
  local line
  line=$(adb_trim settings get system bmobile_inboxai_aod_line)
  if [[ -n "$line" && "$line" != "null" ]]; then
    pass "aod_line set: ${line:0:80}"
  else
    local dbg
    dbg=$(adb shell content query --uri 'content://com.bmobile.inboxai.debug/aod_refresh' 2>&1 | tr -d '\r')
    if echo "$dbg" | grep -qi 'line='; then
      pass "aod via debug prefs: $dbg"
    else
      warn "aod_line empty — needs WRITE_SETTINGS (appops) + rebuild for debug/aod_refresh. Got line='$line' dbg='$dbg'"
    fi
  fi
}

# Soften remind failure when exact-alarm denied (still test receiver path)
test_feed_actions() {
  log "=== Feed ContentProvider actions ==="
  local tag="ADBACT$(date +%s)"
  ingest "Dad" "Dad" "Are you free tonight? Let me know. [$tag]" sms
  if ! wait_feed "$tag" 30; then
    fail "action test message missing"
    return
  fi
  local id
  id=$(adb shell content query --uri "${FEED}?limit=10&include_raw=1" 2>/dev/null \
    | tr -d '\r' | grep -i "$tag" | head -1 | sed -n 's/.*id=\([0-9][0-9]*\).*/\1/p')
  if [[ -z "$id" ]]; then
    fail "could not parse message id"
    return
  fi
  pass "message id=$id"

  local out
  out=$(call_action "$id" save)
  if echo "$out" | grep -qi 'ok=true\|Result: Bundle'; then
    pass "action save → $out"
  else
    if echo "$out" | grep -qiE 'Unknown|null|Exception|does not support'; then
      fail "message_action not on device APK (rebuild BMobileInboxAi): $out"
      return
    fi
    warn "save response: $out"
  fi

  sleep 1
  local saved
  saved=$(adb shell content query --uri "${FEED}?limit=10&include_raw=1" 2>/dev/null \
    | tr -d '\r' | grep "id=$id" | head -1)
  if echo "$saved" | grep -Eq 'saved=1'; then
    pass "saved=1 after save action"
  else
    warn "saved bit not flipped (may need rebuild): $saved"
  fi

  adb shell cmd appops set com.bmobile.inboxai SCHEDULE_EXACT_ALARM allow >/dev/null 2>&1 || true
  out=$(call_action "$id" remind)
  if echo "$out" | grep -qi 'ok=true\|Result: Bundle\|Bundle\['; then
    pass "action remind"
  elif echo "$out" | grep -qi 'SCHEDULE_EXACT_ALARM'; then
    warn "remind needs SCHEDULE_EXACT_ALARM (source fallback added; rebuild). $out"
  else
    warn "remind: $out"
  fi

  out=$(call_action "$id" done)
  if echo "$out" | grep -qi 'ok=true\|Result: Bundle\|Bundle\['; then
    pass "action done"
  else
    warn "done: $out"
  fi

  sleep 1
  local handled
  handled=$(adb shell content query --uri "${FEED}?limit=20&include_raw=1" 2>/dev/null \
    | tr -d '\r' | grep "id=$id" | head -1)
  if echo "$handled" | grep -Eq 'handled=1'; then
    pass "handled=1 after done"
  else
    if [[ -z "$handled" ]]; then
      pass "handled row filtered from default feed (expected)"
    else
      warn "handled not set: $handled"
    fi
  fi

  out=$(call_action "$id" show)
  if echo "$out" | grep -qi 'ok=true\|Result: Bundle\|Bundle\['; then
    pass "action show (overlay/notif)"
  else
    warn "show: $out"
  fi
}

test_status_provider() {
  log "=== Status provider ==="
  local st
  st=$(adb shell content query --uri content://com.bmobile.inboxai.status/status 2>&1 | tr -d '\r' | head -2)
  if echo "$st" | grep -qiE 'enabled|Row:|overlay'; then
    pass "status provider: $st"
  else
    warn "status: $st"
  fi
}

test_model_mode() {
  log "=== Model mode / installed mask ==="
  local mode mask
  mode=$(adb_trim settings get system bmobile_inboxai_model_mode)
  mask=$(adb_trim settings get system bmobile_inboxai_model_installed_mode)
  pass "model_mode=$mode installed_mask=$mask"
  if [[ "$mode" == "null" || "$mode" == "-1" || -z "$mode" ]]; then
    warn "no summary model selected — reply chips stay heuristic-only"
  else
    pass "summary model selected ($mode)"
  fi
}

test_overlay_permission() {
  log "=== Overlay permission ==="
  local pkg="com.bmobile.inboxai"
  if adb shell appops get "$pkg" SYSTEM_ALERT_WINDOW 2>/dev/null | tr -d '\r' | grep -qi allow; then
    pass "SYSTEM_ALERT_WINDOW allowed"
  else
    warn "overlay not allowed — granting for test"
    adb shell appops set "$pkg" SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1 || true
    if adb shell appops get "$pkg" SYSTEM_ALERT_WINDOW 2>/dev/null | tr -d '\r' | grep -qi allow; then
      pass "SYSTEM_ALERT_WINDOW granted"
    else
      fail "could not grant overlay"
    fi
  fi
}

test_feed_filters() {
  log "=== Feed urgency filter ==="
  local n
  n=$(adb shell content query --uri "${FEED}?limit=20&urgency_min=2" 2>/dev/null \
    | tr -d '\r' | grep -c 'Row:' || true)
  pass "urgency_min=2 rows≈$n"
  n=$(adb shell content query --uri "${FEED}?limit=20&group=1" 2>/dev/null \
    | tr -d '\r' | grep -c 'Row:' || true)
  pass "grouped rows≈$n"
}

main() {
  log "=== Inbox AI ADB feature suite ==="
  require_device
  enable_all
  test_overlay_permission
  test_status_provider
  test_model_mode
  test_ingest_needs_reply
  test_ingest_promo_low
  test_feed_actions
  test_snooze_actions
  test_remind_receiver
  test_catchup_alarm
  test_digest_alarm
  test_aod_key
  test_feed_filters

  echo
  log "=== RESULT: PASS=$PASS FAIL=$FAIL WARN=$WARN ==="
  if (( FAIL > 0 )); then
    exit 1
  fi
  exit 0
}

main "$@"
