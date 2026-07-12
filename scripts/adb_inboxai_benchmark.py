#!/usr/bin/env python3
"""Benchmark Inbox AI heuristic + installed LLM tiers via InboxDebugProvider."""
import json
import re
import statistics
import subprocess
import sys
import urllib.parse
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

# Mode bit map must match InboxModelSettings.modeToBit (1 << mode).
KNOWN_MODES = {
    0: "Quick",
    1: "Smart",
    2: "Better",
    3: "Swift",
    4: "Scholar",
    5: "Ultimate",
    6: "Historian",
    7: "Plus",
    9: "Tiny",
    10: "Flash",
    11: "Super",
}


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
    if adb("shell", "pm", "path", "com.bmobile.inboxai").returncode != 0:
        die("BMobileInboxAi not installed")
    adb("shell", "settings", "put", "system", "bmobile_inboxai_diagnostics", "1")
    adb("shell", "settings", "put", "system", "bmobile_inboxai_enabled", "1")
    adb("shell", "am", "broadcast", "-a", "com.bmobile.ai.action.UNLOAD_LLM_PEER",
        "-p", "com.bmobile.tutor")
    adb("shell", "am", "broadcast", "-a", "com.bmobile.ai.action.SYNC_SHARED_MODEL",
        "-p", "com.bmobile.inboxai", "--ei", "target_mode", "9")


def parse_status(raw: str):
    fields = {}
    for key in ("model_mode", "model_ready", "installed_modes_mask", "model_label",
                "model_loaded", "model_loadable"):
        m = re.search(rf"{key}=([^,]+)", raw)
        if m:
            fields[key] = m.group(1).strip()
    return fields


def installed_modes():
    out = content_query("content://com.bmobile.inboxai.status/status")
    st = parse_status(out.stdout)
    try:
        mask = int(st.get("installed_modes_mask", "0") or "0")
    except ValueError:
        mask = 0
    modes = [(-2, "Heuristic")]
    for mode, label in KNOWN_MODES.items():
        if mask & (1 << mode):
            modes.append((mode, label))
    if len(modes) == 1:
        print("WARNING: no LLM tiers installed (mask=0); benchmark heuristic only")
    else:
        print(f"Installed tiers: {[l for _, l in modes if _ >= 0]} (mask={mask})")
    return modes, st


def parse_row(raw: str):
    blob = " ".join(s.strip() for s in raw.splitlines() if s.strip())
    blob = re.sub(r"^Row:\s*\d+\s*", "", blob)
    fields = {}
    for key in ("status", "source", "summary", "latency_ms", "model_mode", "expect_pass"):
        m = re.search(rf",\s*{key}=([^,]+)$", blob) if key == "expect_pass" else re.search(
            rf"{key}=([^,]+)", blob)
        if m:
            fields[key] = m.group(1).strip()
    m = re.search(r"summary=(.*),\s*latency_ms=", blob)
    if m:
        fields["summary"] = m.group(1).strip()
    return fields


def summarize(sender, title, body, mode, timeout_ms=45000):
    params = urllib.parse.urlencode({
        "sender": sender, "title": title, "body": body,
        "mode": str(mode), "timeout_ms": str(timeout_ms),
    })
    uri = f"content://com.bmobile.inboxai.debug/summarize?{params}"
    out = content_query(uri)
    if "status=" not in out.stdout:
        return {"status": "ERR", "latency_ms": "0", "source": "NONE"}
    return parse_row(out.stdout)


def pct(values, p):
    if not values:
        return 0
    s = sorted(values)
    return s[min(int(len(s) * p / 100), len(s) - 1)]


def main():
    ensure_device()
    out_dir = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "scripts" / f"benchmark_{datetime.now():%Y%m%d_%H%M%S}"
    out_dir.mkdir(parents=True, exist_ok=True)

    modes, status = installed_modes()
    samples = [
        ("Mum", "Mum", "Pick up milk on the way home"),
        ("School", "School", "Homework due tomorrow"),
        ("Boss", "Boss", "Meeting at 3pm please confirm"),
    ]
    report = {"device_status": status}
    print("=== Inbox AI benchmark ===\n")
    for mode, label in modes:
        times = []
        print(f"{label} (mode={mode})")
        for sender, title, body in samples:
            fields = summarize(sender, title, body, mode)
            ms = int(fields.get("latency_ms", 0) or 0)
            times.append(ms)
            st = fields.get("status")
            print(f"  {ms:5d} ms  [{st}]  {body[:40]}")
            if mode >= 0 and (st == "ERROR" or "[load_failed]" in (fields.get("summary") or "")
                              or "[low_memory]" in (fields.get("summary") or "")
                              or "[unsupported]" in (fields.get("summary") or "")):
                print(f"         → {(fields.get('summary') or '')[:80]}")
        report[label] = {
            "mode": mode,
            "samples_ms": times,
            "avg_ms": round(statistics.mean(times), 1) if times else 0,
            "p95_ms": pct(times, 95),
        }
        print(f"  avg={report[label]['avg_ms']} ms  p95={report[label]['p95_ms']} ms\n")

    stats = content_query("content://com.bmobile.inboxai.debug/stats")
    report["diagnostics"] = stats.stdout.strip()[:500]
    (out_dir / "inbox_benchmark.json").write_text(json.dumps(report, indent=2))
    print(f"Saved: {out_dir / 'inbox_benchmark.json'}")


if __name__ == "__main__":
    main()
