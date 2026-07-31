#!/usr/bin/env bash
# Send test messages via debug ingest, then show what was stored and summarized.
#
# Usage:
#   vendor/bmobile/inboxai/scripts/adb_inboxai_messages_test.sh
#   vendor/bmobile/inboxai/scripts/adb_inboxai_messages_test.sh --wait 30
#   vendor/bmobile/inboxai/scripts/adb_inboxai_messages_test.sh --one "Custom body text"
#   vendor/bmobile/inboxai/scripts/adb_inboxai_messages_test.sh --verbose
#
# Requires: adb, connected userdebug/device with com.bmobile.inboxai installed.
# Enable Inbox AI in Settings first, or this script will turn it on via settings put.
set -uo pipefail

WAIT_SECS="${WAIT_SECS:-20}"
RUN_VERBOSE=0
SINGLE_BODY=""

PASS=0
FAIL=0
WARN=0

log() { echo "[$(date +%H:%M:%S)] $*"; }

pass() { PASS=$((PASS + 1)); echo "  PASS  $*"; }
fail() { FAIL=$((FAIL + 1)); echo "  FAIL  $*" >&2; }
warn() { WARN=$((WARN + 1)); echo "  WARN  $*"; }

adb_trim() { adb shell "$@" 2>/dev/null | tr -d '\r'; }

usage() {
  sed -n '2,12p' "$0" | sed 's/^# \?//'
  exit 0
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --wait)
      WAIT_SECS="${2:-20}"
      shift 2
      ;;
    --one)
      SINGLE_BODY="${2:-}"
      shift 2
      ;;
    --verbose|-v) RUN_VERBOSE=1; shift ;;
    -h|--help) usage ;;
    *) echo "Unknown option: $1" >&2; usage ;;
  esac
done

preflight() {
  log "=== Preflight ==="
  adb wait-for-device
  if ! adb_trim pm path com.bmobile.inboxai | grep -q 'package:'; then
    fail "com.bmobile.inboxai not installed"
    exit 1
  fi
  pass "com.bmobile.inboxai installed"
}

prepare_inbox() {
  log "=== Enable Inbox AI for test ==="
  adb shell settings put system bmobile_inboxai_enabled 1 >/dev/null 2>&1 || true
  adb shell settings put system bmobile_inboxai_diagnostics 1 >/dev/null 2>&1 || true
  adb shell settings put system bmobile_inboxai_out_feed 1 >/dev/null 2>&1 || true
  adb shell settings put system bmobile_inboxai_ingest_calls 1 >/dev/null 2>&1 || true
  local enabled
  enabled=$(adb_trim settings get system bmobile_inboxai_enabled)
  if [[ "$enabled" == "1" ]]; then
    pass "bmobile_inboxai_enabled=1"
  else
    warn "could not set bmobile_inboxai_enabled (got $enabled)"
  fi
  log "  status: $(adb shell content query --uri content://com.bmobile.inboxai.status/status 2>&1 | tr -d '\r' | head -1)"
}

FEED_URI='content://com.bmobile.inboxai.feed/messages?limit=50&include_raw=1'

feed_dump() {
  adb shell content query --uri "$FEED_URI" 2>&1 | tr -d '\r'
}

feed_row_count() {
  feed_dump | grep -c '^Row:' || true
}

quality_check_summary() {
  local summary="$1"
  if [[ -z "$summary" ]]; then
    fail "empty summary"
    return 1
  fi
  local lower
  lower=$(echo "$summary" | tr '[:upper:]' '[:lower:]')
  if echo "$lower" | grep -qE 'as an ai|i am an ai|i''m sorry|unable to help|british english|here to help you|follow these steps|having trouble downloading'; then
    fail "summary looks like LLM refusal: $summary"
    return 1
  fi
  pass "summary quality OK"
  return 0
}

send_debug_ingest() {
  local source="$1"
  local sender="$2"
  local title="$3"
  local body="$4"
  local package="${5:-com.google.android.apps.messaging}"
  # Single-quoted adb shell so spaces in body/title survive on-device parsing.
  adb shell "am broadcast -a com.bmobile.inboxai.action.DEBUG_INGEST \
    -n com.bmobile.inboxai/.ingest.DebugIngestReceiver \
    --es source $(printf %q "$source") \
    --es sender $(printf %q "$sender") \
    --es title $(printf %q "$title") \
    --es body $(printf %q "$body") \
    --es package $(printf %q "$package")" >/dev/null 2>&1
}

wait_for_new_rows() {
  local before="$1"
  local want_min="$2"
  local deadline=$((SECONDS + WAIT_SECS))
  while (( SECONDS < deadline )); do
    local now
    now=$(feed_row_count)
    if (( now >= before + want_min )); then
      return 0
    fi
    sleep 1
  done
  return 1
}

wait_for_marker() {
  local marker="$1"
  local deadline=$((SECONDS + WAIT_SECS))
  while (( SECONDS < deadline )); do
    if feed_dump | grep -q "$marker"; then
      return 0
    fi
    sleep 1
  done
  return 1
}

send_test_message() {
  local id="$1"
  local source="$2"
  local sender="$3"
  local title="$4"
  local body="$5"
  local marker="INBOXADB_${id}"

  log "=== Send test $id ($source) ==="
  log "  IN:  $body"
  local before
  before=$(feed_row_count)
  send_debug_ingest "$source" "$sender" "$title" "${body} [${marker}]"
  if wait_for_marker "$marker"; then
    pass "stored row contains marker $marker in raw_body"
    local row
    row=$(feed_dump | grep "$marker" | head -1)
    local summary
    summary=$(sed -n 's/.*summary=\([^,]*\),.*/\1/p' <<<"$row")
    quality_check_summary "$summary" || true
  elif wait_for_new_rows "$before" 1; then
    warn "feed grew but marker $marker not seen — check summary text below"
  else
    fail "no new feed row within ${WAIT_SECS}s for test $id"
    if [[ "$RUN_VERBOSE" -eq 1 ]]; then
      adb logcat -d -s InboxAI:* 2>/dev/null | tail -20 || true
    fi
    return 1
  fi
}

print_feed() {
  log "=== Feed provider (IN raw_body → OUT summary) ==="
  local out
  out=$(feed_dump)
  if ! echo "$out" | grep -q '^Row:'; then
    warn "feed empty"
    echo "$out"
    return
  fi
  echo "$out" | while IFS= read -r line; do
    [[ "$line" =~ ^Row: ]] || continue
    local id source sender title raw summary display
    id=$(sed -n 's/.* id=\([^,]*\),.*/\1/p' <<<"$line")
    source=$(sed -n 's/.*source_type=\([^,]*\),.*/\1/p' <<<"$line")
    sender=$(sed -n 's/.*sender=\([^,]*\),.*/\1/p' <<<"$line")
    title=$(sed -n 's/.*title=\([^,]*\),.*/\1/p' <<<"$line")
    raw=$(sed -n 's/.*raw_body=\([^,]*\), summary=.*/\1/p' <<<"$line")
    if [[ -z "$raw" ]]; then
      raw=$(sed -n 's/.*raw_body=\([^,]*\),.*/\1/p' <<<"$line")
    fi
    summary=$(sed -n 's/.*summary=\([^,]*\),.*/\1/p' <<<"$line")
    display=$(sed -n 's/.*display_line=\(.*\)/\1/p' <<<"$line")
    echo "--- id=$id source=$source from=$sender ---"
    echo "  IN (raw):  $raw"
    echo "  OUT:       $summary"
    echo "  feed line: $display"
    echo
  done
}

print_sqlite() {
  log "=== SQLite inbox_ai.db (fallback if feed raw unavailable) ==="
  local sql="SELECT id, source_type, sender, raw_body, summary, saved FROM message_records ORDER BY id DESC LIMIT 10;"
  local out
  out=$(adb shell run-as com.bmobile.inboxai sqlite3 databases/inbox_ai.db "$sql" 2>&1 | tr -d '\r')
  if echo "$out" | grep -qiE 'not debuggable|cannot run|No such file|Error|unknown command'; then
    out=$(adb shell su 0 sqlite3 "/data/user/0/com.bmobile.inboxai/databases/inbox_ai.db" "$sql" 2>&1 | tr -d '\r' || true)
  fi
  if echo "$out" | grep -qiE 'not debuggable|cannot run|No such file|Error|unknown command|not found'; then
    warn "sqlite dump unavailable — use feed include_raw=1 above on updated APK"
    return
  fi
  if [[ -z "$out" ]]; then
    warn "sqlite returned no rows"
    return
  fi
  echo "$out" | while IFS='|' read -r id source sender raw summary saved; do
    echo "--- db id=$id source=$source from=$sender saved=$saved ---"
    echo "  IN (raw_body): $raw"
    echo "  OUT (summary): $summary"
    echo
  done
  pass "sqlite dump OK"
}

print_status() {
  log "=== Status after ingest ==="
  adb shell content query --uri content://com.bmobile.inboxai.status/status 2>&1 | tr -d '\r' | while read -r line; do
    log "  $line"
  done
}

print_log_hints() {
  if [[ "$RUN_VERBOSE" -eq 1 ]]; then
    log "=== Recent InboxAI logcat ==="
    adb logcat -d -s InboxAI:* 2>/dev/null | tail -40 || true
  fi
}

run_default_suite() {
  send_test_message 1 notification "Mum" "Mum" \
    "Pick up milk on the way home"
  send_test_message 2 notification "Alice" "Alice" \
    "Can you review the doc before standup?"
  send_test_message 3 sms "Bob" "Bob" \
    "Meeting moved to 3pm — bring the slides"
  send_test_message 4 call "Mom" "Missed call" \
    "2 missed calls from Mom"
}

run_single() {
  send_test_message 1 notification "ADB" "Test" "$SINGLE_BODY"
}

print_summary() {
  log "=== Summary ==="
  echo "  PASS=$PASS  FAIL=$FAIL  WARN=$WARN"
  echo
  if [[ "$FAIL" -eq 0 ]]; then
    echo "Message ingest test finished. Compare IN (raw) vs OUT (summary) above."
    echo "Also check: Settings → BMobile settings → Inbox AI → Recent summaries"
    exit 0
  fi
  echo "Some ingest checks failed. Try:"
  echo "  - Enable Inbox AI in Settings"
  echo "  - Increase wait: --wait 45 (LLM inference is slow)"
  echo "  - Verbose logs: --verbose"
  echo "  - Download model in Settings if summaries stay empty"
  exit 1
}

main() {
  log "Inbox AI messages adb test (wait=${WAIT_SECS}s per message)"
  preflight
  prepare_inbox
  if [[ -n "$SINGLE_BODY" ]]; then
    run_single
  else
    run_default_suite
  fi
  print_feed
  print_sqlite
  print_status
  print_log_hints
  print_summary
}

main "$@"
