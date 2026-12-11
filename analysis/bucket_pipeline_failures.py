#!/usr/bin/env python3
"""Buckets every EvoSuite JUnit failure on V2 (results/<model>/<module>/junit_v2.log) by cause.

Output: analysis/pipeline_failure_buckets.csv (one row per failing test) and a per-pair summary on stdout.
"""

import csv
import re
import sys
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
KEY = ROOT / "human_review" / "panel" / "UNBLINDING_KEY.csv"
OUT = ROOT / "analysis" / "pipeline_failure_buckets.csv"

FAIL_HEADER = re.compile(r"^(\d+)\) (\w+)\(([\w.$]+)\)\s*$")


def classify(first_line: str) -> str:
    if re.search(r"NoSuchMethodError|NoSuchFieldError|IllegalAccessError|NoClassDefFoundError|InstantiationError", first_line):
        return "INTERNAL_API_COUPLING"
    if "Exception was not thrown in" in first_line:
        return "THROW_SITE_RELOCATED"
    if re.search(r"^java\.lang\.AssertionError: expected", first_line) or "ComparisonFailure" in first_line:
        return "VALUE_MISMATCH"
    if re.search(r"Expected exception|should have thrown|^java\.lang\.AssertionError: Expecting exception", first_line):
        return "MISSING_EXCEPTION"
    return "OTHER_EXCEPTION"


def parse_log(path: Path):
    lines = path.read_text(encoding="utf-8", errors="ignore").splitlines()
    for i, line in enumerate(lines):
        m = FAIL_HEADER.match(line)
        if m and i + 1 < len(lines):
            detail = lines[i + 1].strip()
            yield m.group(2), detail, classify(detail)


def main() -> None:
    pairs = list(csv.DictReader(KEY.open(encoding="utf-8")))
    rows = []
    for p in pairs:
        log = ROOT / "results" / p["model"] / p["module_id"] / "junit_v2.log"
        if not log.is_file():
            print(f"{p['pair_id']}: no junit_v2.log", file=sys.stderr)
            continue
        for test, detail, bucket in parse_log(log):
            rows.append({"pair_id": p["pair_id"], "module_id": p["module_id"], "model": p["model"],
                         "test": test, "bucket": bucket, "first_line": detail[:300]})

    with OUT.open("w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["pair_id", "module_id", "model", "test", "bucket", "first_line"])
        w.writeheader()
        w.writerows(rows)

    for p in pairs:
        c = Counter(r["bucket"] for r in rows if r["pair_id"] == p["pair_id"])
        print(f"{p['pair_id']} {p['module_id']} {p['model']:8} " + (", ".join(f"{k}={v}" for k, v in sorted(c.items())) or "no failures"))


if __name__ == "__main__":
    main()
