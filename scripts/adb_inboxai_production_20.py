#!/usr/bin/env python3
"""Inbox AI production suite — 20 wired checks for IN/OUT ingest, flagging, NLS.

Usage:
  python3 vendor/bmobile/inboxai/scripts/adb_inboxai_production_20.py
  python3 vendor/bmobile/inboxai/scripts/adb_inboxai_production_20.py /path/to/out_dir

Exits 0 only when all 20 tests pass.
"""
from __future__ import annotations

import json
import re
import subprocess
import sys
import time
import urllib.parse
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def adb(*args: str) -> subprocess.CompletedProcess:
    return subprocess.run(["adb", *args], capture_output=True, text=True)


def die(msg: str) -> None:
    print(f"ERROR: {msg}", file=sys.stderr)
    sys.exit(1)


def content_query(uri: str) -> str:
    # Double-quote URI so content CLI does not treat mode=-2 as a flag.
    r = adb("shell", f'content query --uri "{uri}"')
    return (r.stdout or "") + (r.stderr or "")


def settings_put(key: str, value: str) -> None:
    adb("shell", "settings", "put", "system", key, value)


def settings_get(key: str) -> str:
    return adb("shell", "settings", "get", "system", key).stdout.strip()


def parse_fields(raw: str) -> dict:
    blob = " ".join(s.strip() for s in raw.splitlines() if s.strip())
    blob = re.sub(r"^Row:\s*\d+\s*", "", blob)
    fields: dict = {}
    m = re.search(r"summary=(.*?)(?=,\s*(?:latency_ms|model_mode|urgency|expect_pass|timestamp)=)", blob)
    if m:
        fields["summary"] = m.group(1).strip()
    for key in (
        "status", "source", "latency_ms", "model_mode", "urgency", "expect_pass",
        "enabled", "overlay_granted", "model_ready", "model_loadable", "feed_count",
        "count_today", "installed_modes_mask", "download_error",
    ):
        m = re.search(rf"{key}=([^,\n]+)", blob)
        if m:
            fields[key] = m.group(1).strip()
    if "hits_json=" in blob:
        m = re.search(r"hits_json=(\{.*\})", blob)
        if m:
            fields["hits_json"] = m.group(1)
    return fields


def probe_ingest(
    sender: str,
    title: str,
    body: str,
    *,
    source: str = "sms",
    direction: str = "IN",
    timeout_ms: int = 20000,
) -> dict:
    params = urllib.parse.urlencode(
        {
            "sender": sender,
            "title": title,
            "body": body,
            "source": source,
            "direction": direction,
            "timeout_ms": str(timeout_ms),
        }
    )
    return parse_fields(content_query(f"content://com.bmobile.inboxai.debug/ingest?{params}"))


def probe_summarize_heuristic(sender: str, title: str, body: str) -> dict:
    params = urllib.parse.urlencode(
        {
            "sender": sender,
            "title": title,
            "body": body,
            "mode": "-2",
            "expect": "milk" if "milk" in body.lower() else body.split()[0].lower(),
        }
    )
    return parse_fields(content_query(f"content://com.bmobile.inboxai.debug/summarize?{params}"))


class Suite:
    def __init__(self) -> None:
        self.results: list[dict] = []

    def check(self, name: str, ok: bool, detail: str = "") -> None:
        self.results.append({"id": len(self.results) + 1, "name": name, "pass": ok, "detail": detail})
        mark = "PASS" if ok else "FAIL"
        print(f"  [{len(self.results):02d}/20] {mark}  {name}" + (f" — {detail}" if detail else ""))

    @property
    def passed(self) -> int:
        return sum(1 for r in self.results if r["pass"])

    @property
    def failed(self) -> int:
        return sum(1 for r in self.results if not r["pass"])


def wire_device() -> None:
    if adb("get-state").returncode != 0:
        die("No ADB device")
    if "package:" not in adb("shell", "pm", "path", "com.bmobile.inboxai").stdout:
        die("com.bmobile.inboxai not installed")

    settings_put("bmobile_inboxai_enabled", "1")
    settings_put("bmobile_inboxai_diagnostics", "1")
    settings_put("bmobile_inboxai_ingest_incoming", "1")
    settings_put("bmobile_inboxai_ingest_calls", "1")
    settings_put("bmobile_inboxai_out_feed", "1")
    # Keep shade clear during tests — summaries go to feed/overlay only.
    settings_put("bmobile_inboxai_out_notif", "0")
    settings_put("bmobile_inboxai_out_overlay", "1")
    settings_put("bmobile_inboxai_journal_enabled", "1")
    settings_put("bmobile_inboxai_journal_outgoing", "1")
    settings_put("bmobile_inboxai_digest_enabled", "1")
    settings_put("bmobile_inboxai_quiet_hours_enabled", "0")
    settings_put("bmobile_inboxai_gate_screen_off", "0")
    settings_put("bmobile_inboxai_gate_dnd", "0")
    adb("shell", "pm", "grant", "com.bmobile.inboxai", "android.permission.POST_NOTIFICATIONS")
    adb(
        "shell",
        "am",
        "broadcast",
        "-a",
        "com.bmobile.inboxai.action.SETTINGS_CHANGED",
        "--ez",
        "clear_notifications",
        "true",
        "-n",
        "com.bmobile.inboxai/.download.ModelDownloadReceiver",
    )
    time.sleep(0.5)


def main() -> int:
    out_dir = Path(sys.argv[1]) if len(sys.argv) > 1 else (
        ROOT / "scripts" / f"prod20_{datetime.now():%Y%m%d_%H%M%S}"
    )
    out_dir.mkdir(parents=True, exist_ok=True)

    print("=== Inbox AI production 20-test suite ===\n")
    wire_device()
    s = Suite()
    marker = f"P20_{int(time.time())}"

    # --- Wiring / connectivity (1–6) ---
    s.check(
        "package installed",
        "package:" in adb("shell", "pm", "path", "com.bmobile.inboxai").stdout,
    )
    s.check("enabled setting", settings_get("bmobile_inboxai_enabled") == "1")
    s.check("ingest incoming on", settings_get("bmobile_inboxai_ingest_incoming") == "1")
    s.check(
        "journal opt-in wired",
        settings_get("bmobile_inboxai_journal_enabled") == "1"
        and settings_get("bmobile_inboxai_journal_outgoing") == "1",
        "suite opts in; product defaults are off",
    )
    nls = adb("shell", "settings", "get", "secure", "enabled_notification_listeners").stdout
    s.check(
        "notification listener connected",
        "com.bmobile.inboxai/.ingest.MessageNotificationListenerService" in nls
        or "com.bmobile.inboxai/com.bmobile.inboxai.ingest.MessageNotificationListenerService" in nls,
        nls.strip()[:120],
    )
    status = parse_fields(content_query("content://com.bmobile.inboxai.status/status"))
    s.check(
        "status provider responds",
        status.get("enabled") == "1",
        f"enabled={status.get('enabled')} overlay={status.get('overlay_granted')}",
    )

    # --- Heuristic summarize (7) ---
    h = probe_summarize_heuristic("Mum", "Mum", "Pick up milk please")
    s.check(
        "heuristic summarize mode=-2",
        h.get("status") == "PASS" and h.get("model_mode") == "-2" and "milk" in (h.get("summary") or "").lower(),
        h.get("summary", "")[:80],
    )

    # --- Incoming ingest (8–11) ---
    in_need = probe_ingest(
        "Mum", "Mum", f"Can you pick up the kids at 3pm? Please confirm. [{marker}_IN1]",
        source="sms", direction="IN",
    )
    s.check(
        "IN sms needs-reply ingest",
        in_need.get("status") == "PASS" and bool(in_need.get("summary")),
        f"urgency={in_need.get('urgency')} summary={in_need.get('summary', '')[:60]}",
    )
    urg = int(in_need.get("urgency") or 0)
    s.check("IN needs-reply urgency>=ACTION(2)", urg >= 2, f"urgency={urg}")

    in_notif = probe_ingest(
        "Alice", "Alice", f"Review the doc before standup [{marker}_IN2]",
        source="notification", direction="IN",
    )
    s.check(
        "IN notification ingest",
        in_notif.get("status") == "PASS",
        in_notif.get("summary", "")[:70],
    )

    in_call = probe_ingest(
        "Mom", "Missed call", f"2 missed calls from Mom [{marker}_CALL]",
        source="call", direction="IN",
    )
    s.check(
        "IN call ingest",
        in_call.get("status") == "PASS",
        f"urgency={in_call.get('urgency')} {in_call.get('summary', '')[:50]}",
    )

    # --- Outgoing ingest (12–13) ---
    out1 = probe_ingest(
        "Dad", "Dad", f"On my way home now [{marker}_OUT1]",
        source="sms", direction="OUT",
    )
    s.check(
        "OUT sms ingest",
        out1.get("status") == "PASS" and "sent" in (out1.get("summary") or "").lower(),
        out1.get("summary", "")[:70],
    )
    out2 = probe_ingest(
        "Team", "Team", f"Running 10 minutes late [{marker}_OUT2]",
        source="notification", direction="OUT",
    )
    s.check(
        "OUT notification ingest",
        out2.get("status") == "PASS",
        out2.get("summary", "")[:70],
    )

    # --- Flagging / journal (14–16) ---
    flagged = probe_ingest(
        "Kid", "Kid", f"That was so stupid I hate this [{marker}_FLAG]",
        source="sms", direction="IN",
    )
    s.check(
        "flagged IN ingest stores summary",
        flagged.get("status") == "PASS",
        flagged.get("summary", "")[:70],
    )
    hits_raw = content_query("content://com.bmobile.inboxai.debug/journal_hits?days=1&limit=50")
    hits = parse_fields(hits_raw)
    hit_blob = hits.get("hits_json") or hits_raw
    s.check(
        "journal flags hate/stupid",
        "hate" in hit_blob and "stupid" in hit_blob,
        hit_blob[:160],
    )
    out_flag = probe_ingest(
        "Kid", "Kid", f"Don't be an idiot about homework [{marker}_OUTFLAG]",
        source="sms", direction="OUT",
    )
    time.sleep(0.4)
    hits2 = content_query("content://com.bmobile.inboxai.debug/journal_hits?days=1&limit=50")
    s.check(
        "journal flags OUT idiot",
        out_flag.get("status") == "PASS" and "idiot" in hits2 and '"direction":"OUT"' in hits2,
        "OUT flag present" if "idiot" in hits2 else hits2[:160],
    )

    # --- Urgency shapes (17–18) ---
    promo = probe_ingest(
        "Shop", "Shop", f"Huge sale discount offer unsubscribe newsletter [{marker}_PROMO]",
        source="sms", direction="IN",
    )
    promo_u = int(promo.get("urgency") or -1)
    s.check(
        "promo urgency LOW(0)",
        promo.get("status") == "PASS" and promo_u == 0,
        f"urgency={promo_u}",
    )
    urgent = probe_ingest(
        "Bank", "Bank", f"Urgent security alert: unauthorized login ASAP [{marker}_URG]",
        source="sms", direction="IN",
    )
    urg_u = int(urgent.get("urgency") or -1)
    s.check(
        "security urgency URGENT(3)",
        urgent.get("status") == "PASS" and urg_u >= 3,
        f"urgency={urg_u}",
    )

    # --- Feed + debug surfaces (19–20) ---
    feed = content_query("content://com.bmobile.inboxai.feed/messages?limit=30&include_raw=1")
    s.check(
        "feed provider lists IN/OUT markers",
        f"{marker}_IN1" in feed and f"{marker}_OUT1" in feed,
        f"rows={feed.count('Row:')}",
    )
    stats = content_query("content://com.bmobile.inboxai.debug/stats")
    aod = content_query("content://com.bmobile.inboxai.debug/aod_refresh")
    s.check(
        "debug stats + aod_refresh wired",
        "stats_json=" in stats and ("OK" in aod or "status=OK" in aod or "TRIGGERED" in aod or "line=" in aod),
        "stats+aod ok",
    )

    report = {
        "device": adb("shell", "getprop", "ro.product.device").stdout.strip(),
        "timestamp": datetime.now().isoformat(timespec="seconds"),
        "pass_count": s.passed,
        "fail_count": s.failed,
        "total": len(s.results),
        "all_pass": s.failed == 0 and len(s.results) == 20,
        "status": status,
        "tests": s.results,
    }
    out_path = out_dir / "inbox_production_20.json"
    out_path.write_text(json.dumps(report, indent=2))
    print(f"\n=== Result: {s.passed}/20 passed, {s.failed} failed ===")
    print(f"Saved: {out_path}")
    if s.failed or len(s.results) != 20:
        print("PRODUCTION GATE: FAIL", file=sys.stderr)
        return 1
    print("PRODUCTION GATE: PASS")
    return 0


if __name__ == "__main__":
    sys.exit(main())
