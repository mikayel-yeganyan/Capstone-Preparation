#!/usr/bin/env python3
"""
Deterministically generates modules.csv in the project root by scanning
rawModules/<project>/*.java and pairing them with refactored/<model>/<project>/*.java.
"""

import csv
import re
import sys
from pathlib import Path

ROOT_DIR = Path(__file__).resolve().parent.parent
RAW_DIR = ROOT_DIR / "rawModules"
REFACTORED_DIR = ROOT_DIR / "refactored"
OUT_CSV = ROOT_DIR / "modules.csv"
LEGACY_SCRIPTS_CSV = ROOT_DIR / "scripts" / "modules.csv"


def extract_fqcn(java_file: Path) -> str:
    text = java_file.read_text(encoding="utf-8", errors="ignore")
    # Strip block and line comments so commented-out package lines are ignored
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"//.*", "", text)
    match = re.search(r"^\s*package\s+([\w.]+)\s*;", text, flags=re.M)
    simple_name = java_file.stem
    return f"{match.group(1)}.{simple_name}" if match else simple_name


def discover_raw_modules() -> list[tuple[str, str, str]]:
    """Returns sorted list of (project, fqcn, simple_name) found in rawModules/."""
    if not RAW_DIR.is_dir():
        sys.exit(f"ERROR: rawModules directory not found: {RAW_DIR}")

    discovered = []
    for proj_dir in sorted(p for p in RAW_DIR.iterdir() if p.is_dir()):
        for java_file in sorted(proj_dir.glob("*.java")):
            fqcn = extract_fqcn(java_file)
            discovered.append((proj_dir.name, fqcn, java_file.stem))
    return discovered


def load_existing_id_map(valid_pairs: set[tuple[str, str]]) -> dict[tuple[str, str], str]:
    """Preserves valid Mxx IDs from an existing modules.csv so cached artifacts stay aligned."""
    id_map: dict[tuple[str, str], str] = {}
    if not OUT_CSV.is_file():
        return id_map

    with OUT_CSV.open("r", encoding="utf-8", errors="ignore", newline="") as f:
        reader = csv.reader(f)
        for row in reader:
            if len(row) < 4:
                continue
            mod_id, project, _model, target_class = [c.strip() for c in row[:4]]
            if re.fullmatch(r"M\d+", mod_id) and (project, target_class) in valid_pairs:
                id_map[(project, target_class)] = mod_id
    return id_map


def assign_module_ids(discovered: list[tuple[str, str, str]]) -> list[tuple[str, str, str, str]]:
    """Assigns deterministic M01..Mnn IDs to each (project, fqcn, simple_name)."""
    valid_pairs = {(proj, fqcn) for proj, fqcn, _ in discovered}
    existing = load_existing_id_map(valid_pairs)

    used_ids = set(existing.values())
    assigned: dict[tuple[str, str], str] = dict(existing)

    # Pin ByteOrderMark to M01 if present and not yet assigned
    bom_key = ("commons.io", "org.apache.commons.io.ByteOrderMark")
    if bom_key in valid_pairs and bom_key not in assigned and "M01" not in used_ids:
        assigned[bom_key] = "M01"
        used_ids.add("M01")

    next_num = 1
    for proj, fqcn, _ in discovered:
        if (proj, fqcn) in assigned:
            continue
        while f"M{next_num:02d}" in used_ids:
            next_num += 1
        mod_id = f"M{next_num:02d}"
        assigned[(proj, fqcn)] = mod_id
        used_ids.add(mod_id)
        next_num += 1

    result = [
        (assigned[(proj, fqcn)], proj, fqcn, simple_name)
        for proj, fqcn, simple_name in discovered
    ]
    result.sort(key=lambda item: (int(item[0][1:]), item[1], item[2]))
    return result


def main() -> None:
    if not REFACTORED_DIR.is_dir():
        sys.exit(f"ERROR: refactored directory not found: {REFACTORED_DIR}")

    models = sorted(m.name for m in REFACTORED_DIR.iterdir() if m.is_dir())
    if not models:
        sys.exit(f"ERROR: No model subdirectories found in {REFACTORED_DIR}")

    discovered = discover_raw_modules()
    if not discovered:
        sys.exit(f"ERROR: No .java files found under {RAW_DIR}")

    modules = assign_module_ids(discovered)

    rows = []
    missing = []
    for mod_id, project, fqcn, simple_name in modules:
        for model in models:
            v2_path = REFACTORED_DIR / model / project / f"{simple_name}.java"
            if v2_path.is_file():
                rows.append((mod_id, project, model, fqcn))
            else:
                missing.append(f"{mod_id} ({model}/{project}/{simple_name}.java)")

    with OUT_CSV.open("w", encoding="utf-8", newline="\n") as f:
        writer = csv.writer(f, lineterminator="\n")
        writer.writerow(["module_id", "project", "model", "target_class"])
        writer.writerows(rows)

    # Remove duplicate scripts/modules.csv so root modules.csv is the single source of truth
    if LEGACY_SCRIPTS_CSV.exists():
        LEGACY_SCRIPTS_CSV.unlink()

    print(f"Generated {OUT_CSV} ({len(modules)} modules x {len(models)} models = {len(rows)} pairs)")
    if missing:
        print("WARNING: Skipped missing refactored files:", file=sys.stderr)
        for item in missing:
            print(f"  - {item}", file=sys.stderr)


if __name__ == "__main__":
    main()