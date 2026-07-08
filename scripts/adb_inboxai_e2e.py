#!/usr/bin/env python3
"""E2E ingest → feed latency for Inbox AI."""
import json
import re
import subprocess
import sys
import urllib.parse
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def adb(*args):
    return subprocess.run(["adb"] + list(args), capture_output=True, text=True)


def content_query(uri: str):
    return adb("shell", f"content query --uri '{uri}'")


def die(msg):
    print(f"ERROR: {msg}", file=sys.stderr)
    sys.exit(1)


def ensure_device():
    if adb("get-state").returncode != 0:
        die("No ADB device")
    adb("shell", "settings", "put", "system", "bmobile_inboxai_diagnostics", "1")
    adb("shell", "settings", "put", "system", "bmobile_inboxai_enabled", "1")


def parse_ingest(raw: str):
    blob = " ".join(s.strip() for s in raw.splitlines() if s.strip())
    blob = re.sub(r"^Row:\s*\d+\s*", "", blob)
    fields = {}
    for key in ("status", "source", "summary", "latency_ms"):
        m = re.search(rf"{key}=([^,]+)", blob)
        if m:
            fields[key] = m.group(1).strip()
    m = re.search(r"summary=(.*),\s*latency_ms=", blob)
    if m:
        fields["summary"] = m.group(1).strip()
    return fields


def probe_ingest(sender, title, body, timeout_ms=15000):
    params = urllib.parse.urlencode({
        "sender": sender, "title": title, "body": body,
        "source": "notification", "timeout_ms": str(timeout_ms),
    })
    uri = f"content://com.bmobile.inboxai.debug/ingest?{params}"
    out = content_query(uri)
    if "status=" not in out.stdout:
        return {"status": "ERR", "latency_ms": "0"}
    return parse_ingest(out.stdout)


def main():
    ensure_device()
    out_dir = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "scripts" / f"e2e_{datetime.now():%Y%m%d_%H%M%S}"
    out_dir.mkdir(parents=True, exist_ok=True)

    cases = [
        ("Alice", "Alice", "Can you review the doc before standup?"),
        ("Mum", "Mum", "Pick up milk please"),
        ("School", "School", "Trip permission slip due Friday"),
    ]
    times = []
    rows = []
    print("=== Inbox AI E2E ingest ===\n")
    for sender, title, body in cases:
        fields = probe_ingest(sender, title, body)
        ms = int(fields.get("latency_ms", 0) or 0)
        times.append(ms)
        ok = fields.get("status") == "PASS"
        rows.append({"sender": sender, "body": body, "ms": ms, "pass": ok,
                     "summary": fields.get("summary", "")})
        print(f"  {'PASS' if ok else 'FAIL'}  {ms:5d} ms  {body[:45]}")

    report = {"cases": rows, "p95_ms": sorted(times)[min(int(len(times) * 0.95), len(times) - 1)] if times else 0,
              "avg_ms": sum(times) / len(times) if times else 0}
    (out_dir / "inbox_e2e.json").write_text(json.dumps(report, indent=2))
    print(f"\nSaved: {out_dir / 'inbox_e2e.json'}")


if __name__ == "__main__":
    main()
