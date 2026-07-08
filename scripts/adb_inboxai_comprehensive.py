#!/usr/bin/env python3
"""Inbox AI summary quality test via InboxDebugProvider."""
import json
import re
import subprocess
import sys
import urllib.parse
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CORPUS = Path(__file__).resolve().parent / "summary_test_corpus.json"
MODES = [(3, "Swift")]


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


def parse_row(raw: str):
    blob = " ".join(s.strip() for s in raw.splitlines() if s.strip())
    blob = re.sub(r"^Row:\s*\d+\s*", "", blob)
    fields = {}
    m = re.search(r",\s*expect_pass=(\d+)\s*$", blob)
    if m:
        fields["expect_pass"] = m.group(1)
        blob = blob[: m.start()]
    m = re.search(r",\s*latency_ms=(\d+)\s*$", blob)
    if m:
        fields["latency_ms"] = m.group(1)
        blob = blob[: m.start()]
    m = re.search(r"summary=(.*)$", blob, re.DOTALL)
    if m:
        fields["summary"] = m.group(1).strip()
        blob = blob[: m.start()].rstrip(", ")
    head = re.match(r"status=([^,]+),\s*source=([^,]+)", blob)
    if head:
        fields["status"] = head.group(1).strip()
        fields["source"] = head.group(2).strip()
    return fields


def summarize(entry, mode):
    expect = ",".join(entry["expect_keywords"])
    params = urllib.parse.urlencode({
        "sender": entry["sender"], "title": entry["title"], "body": entry["body"],
        "mode": str(mode), "expect": expect, "timeout_ms": "45000",
    })
    uri = f"content://com.bmobile.inboxai.debug/summarize?{params}"
    out = content_query(uri)
    if "status=" not in out.stdout:
        return {"status": "ERR", "expect_pass": "0", "summary": ""}
    return parse_row(out.stdout)


def score(entry, fields):
    status = (fields.get("status") or "").upper()
    summary = fields.get("summary") or ""
    if status == "ERROR" or "[load_failed]" in summary:
        return False
    if fields.get("expect_pass") == "1":
        return True
    summary = (fields.get("summary") or "").lower()
    for bad in entry.get("must_not_contain", []):
        if bad.lower() in summary:
            return False
    hits = sum(1 for k in entry["expect_keywords"] if k.lower() in summary)
    need = 2 if len(entry["expect_keywords"]) > 1 else 1
    return hits >= need


def main():
    ensure_device()
    tests = json.loads(CORPUS.read_text())
    out_dir = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "scripts" / f"comprehensive_{datetime.now():%Y%m%d_%H%M%S}"
    out_dir.mkdir(parents=True, exist_ok=True)

    summary = {name: {"pass": 0, "fail": 0, "ms": []} for _, name in MODES}
    results = []
    print(f"Running {len(tests)} messages × {len(MODES)} modes\n")
    for entry in tests:
        row = {"id": entry["id"], "modes": {}}
        for mid, mname in MODES:
            fields = summarize(entry, mid)
            ok = score(entry, fields)
            row["modes"][mname] = {"pass": ok, "summary": fields.get("summary", "")[:120],
                                   "status": fields.get("status"), "ms": fields.get("latency_ms")}
            if ok:
                summary[mname]["pass"] += 1
            else:
                summary[mname]["fail"] += 1
            if fields.get("latency_ms"):
                summary[mname]["ms"].append(int(fields["latency_ms"]))
            mark = "PASS" if ok else "FAIL"
            print(f"  [{mark}] {entry['id']} {mname}: {(fields.get('summary') or '')[:60]}")
        results.append(row)

    report = {"summary": summary, "results": results, "corpus_size": len(tests)}
    (out_dir / "inbox_comprehensive.json").write_text(json.dumps(report, indent=2))
    for mname, s in summary.items():
        total = s["pass"] + s["fail"]
        pct = (100.0 * s["pass"] / total) if total else 0
        print(f"\n{mname}: {s['pass']}/{total} ({pct:.0f}%)")
    print(f"\nSaved: {out_dir / 'inbox_comprehensive.json'}")


if __name__ == "__main__":
    main()
