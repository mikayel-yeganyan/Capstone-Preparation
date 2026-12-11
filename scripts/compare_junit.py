#!/usr/bin/env python3
"""Compares the V1 and V2 JUnit runs made under the same conditions (both under Chicory).

A test counts against V2 only if it fails on V2 and passes on V1. Each such failure is then split into:
  api       -- observable through V1's public/protected API (counts toward the verdict)
  internal  -- the EvoSuite test reached into something a refactoring may legitimately change:
               private/package-private members (IllegalAccessError, linkage errors on non-public members)
               or the frame an exception is thrown from ("Exception was not thrown in X but in Y").

Usage: compare_junit.py <v1_log> <v2_log> <v1_bin> <javap> <details_csv>
Prints "<v2_only_api> <v2_only_internal>". Exit 3 if either log has no JUnit summary (run crashed).
"""

import csv
import re
import subprocess
import sys
from pathlib import Path

FAIL_HEADER = re.compile(r"^(\d+)\) (\w+)\(([\w.$]+)\)\s*$")
SUMMARY = re.compile(r"^(OK \(\d+ tests?\)|Tests run: \d+,\s+Failures: \d+)", re.M)
LINKAGE = re.compile(r"java\.lang\.(NoSuchMethodError|NoSuchFieldError|NoClassDefFoundError|AbstractMethodError|InstantiationError|IncompatibleClassChangeError)")
METHOD_REF = re.compile(r"'(?:\S+ )?([\w.$]+)\.([\w<>$]+)\(([^)]*)\)'")


def parse_failures(log: Path) -> dict[str, str]:
    lines = log.read_text(encoding="utf-8", errors="ignore").splitlines()
    failures = {}
    for i, line in enumerate(lines):
        m = FAIL_HEADER.match(line)
        if m:
            failures[m.group(2)] = lines[i + 1].strip() if i + 1 < len(lines) else ""
    return failures


def has_summary(log: Path) -> bool:
    return bool(SUMMARY.search(log.read_text(encoding="utf-8", errors="ignore")))


_javap_cache: dict[str, list[str] | None] = {}


def javap(javap_bin: str, v1_bin: str, cls: str) -> list[str] | None:
    if cls not in _javap_cache:
        r = subprocess.run([javap_bin, "-p", "-cp", v1_bin, cls], capture_output=True, text=True)
        _javap_cache[cls] = r.stdout.splitlines() if r.returncode == 0 else None
    return _javap_cache[cls]


def class_is_public(javap_bin: str, v1_bin: str, cls: str) -> bool:
    # A nested class is only reachable if it and every enclosing class are public.
    parts = cls.split("$")
    for n in range(1, len(parts) + 1):
        name = "$".join(parts[:n])
        out = javap(javap_bin, v1_bin, name)
        if out is None:
            return False
        decl = next((l for l in out if re.search(r"\b(class|interface|enum|record)\s", l)), "")
        if not decl.lstrip().startswith("public"):
            return False
    return True


def member_is_api(javap_bin: str, v1_bin: str, owner: str, name: str, params: str) -> bool:
    out = javap(javap_bin, v1_bin, owner)
    if out is None or not class_is_public(javap_bin, v1_bin, owner):
        return False
    params = ", ".join(p.strip() for p in params.split(",")) if params.strip() else ""
    wanted = f"{owner}({params})" if name == "<init>" else f"{name}({params})"
    for line in out:
        sig = line.strip().replace("...", "[]")
        if wanted in sig and sig.startswith(("public", "protected")):
            return True
    return False


def classify(detail: str, javap_bin: str, v1_bin: str) -> str:
    if "IllegalAccessError" in detail or "Exception was not thrown in" in detail:
        return "internal"
    if LINKAGE.search(detail):
        m = METHOD_REF.search(detail)
        if m and not member_is_api(javap_bin, v1_bin, m.group(1), m.group(2), m.group(3)):
            return "internal"
        if m:
            return "api"
        # Field/class linkage errors without a parsable signature: count conservatively.
        return "api"
    return "api"


def main() -> None:
    v1_log, v2_log, v1_bin, javap_bin, details = sys.argv[1:6]
    v1_log, v2_log = Path(v1_log), Path(v2_log)
    if not has_summary(v1_log) or not has_summary(v2_log):
        sys.exit(3)

    v1_fail = parse_failures(v1_log)
    v2_fail = parse_failures(v2_log)
    rows = []
    for test, detail in sorted(v2_fail.items()):
        if test in v1_fail:
            kind = "also_fails_on_v1"
        else:
            kind = classify(detail, javap_bin, v1_bin)
        rows.append({"test": test, "kind": kind, "first_line": detail[:300]})

    with open(details, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["test", "kind", "first_line"])
        w.writeheader()
        w.writerows(rows)

    api = sum(r["kind"] == "api" for r in rows)
    internal = sum(r["kind"] == "internal" for r in rows)
    print(f"{api} {internal}")


if __name__ == "__main__":
    main()
