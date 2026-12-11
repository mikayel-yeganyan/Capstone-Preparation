#!/usr/bin/env python3
"""
Pre-registered, seeded selection of the human-review panel and generation of the
blinded review packet.

Panel: one (V1, V2) pair per module in modules.csv. Models are assigned so that each
model appears equally often (12 modules / 4 models = 3 each). Pair IDs and each
reviewer's presentation order are shuffled with the same fixed seed, so the panel is
reproducible and was fixed before any review or pipeline result was looked at.

Outputs (under human_review/):
  panel/panel_manifest.csv   pair_id -> module, class (no model; safe to share)
  panel/UNBLINDING_KEY.csv   pair_id -> model (keep away from reviewers)
  packet/review_orders.csv   per-reviewer presentation order
  packet/Pxx/                V1_legacy/, V2_refactored/, changes.diff
"""

import csv
import difflib
import random
import shutil
import sys
from collections import OrderedDict
from pathlib import Path

SEED = 20261210
REVIEWERS = ["R1", "R2"]

ROOT = Path(__file__).resolve().parent.parent
MODULES_CSV = ROOT / "modules.csv"
RAW_DIR = ROOT / "rawModules"
REFACTORED_DIR = ROOT / "refactored"
OUT = ROOT / "human_review"
PANEL_DIR = OUT / "panel"
PACKET_DIR = OUT / "packet"


def load_modules():
    modules = OrderedDict()
    with MODULES_CSV.open(encoding="utf-8", newline="") as f:
        for row in csv.DictReader(f):
            key = row["module_id"]
            entry = modules.setdefault(
                key, {"project": row["project"], "target_class": row["target_class"], "models": []}
            )
            entry["models"].append(row["model"])
    return modules


def assign_models(modules, rng):
    models = sorted({m for e in modules.values() for m in e["models"]})
    if len(modules) % len(models):
        sys.exit("Module count is not a multiple of model count; balanced assignment impossible.")
    pool = models * (len(modules) // len(models))
    for _ in range(1000):
        rng.shuffle(pool)
        if all(pool[i] in e["models"] for i, e in enumerate(modules.values())):
            return dict(zip(modules.keys(), pool))
    sys.exit("Could not find a balanced assignment where every module has the chosen model.")


def v2_files(model, project, simple_name):
    """The main refactored file plus any helper classes the model split out of it."""
    proj_dir = REFACTORED_DIR / model / project
    main = proj_dir / f"{simple_name}.java"
    extras = sorted(
        p for p in proj_dir.glob(f"{simple_name}*.java")
        if p != main and p.stem not in {s.stem for s in (RAW_DIR / project).glob("*.java")}
    )
    return [main] + extras


def unified_diff(v1, v2_list):
    a = v1.read_text(encoding="utf-8", errors="ignore").splitlines(keepends=True)
    chunks = []
    for v2 in v2_list:
        b = v2.read_text(encoding="utf-8", errors="ignore").splitlines(keepends=True)
        src = a if v2 is v2_list[0] else []
        chunks.extend(difflib.unified_diff(
            src, b,
            fromfile=f"V1_legacy/{v1.name}" if src else "/dev/null",
            tofile=f"V2_refactored/{v2.name}",
            n=3,
        ))
    return "".join(chunks)


def main():
    rng = random.Random(SEED)
    modules = load_modules()
    model_of = assign_models(modules, rng)

    module_ids = list(modules.keys())
    pair_ids = [f"P{i:02d}" for i in range(1, len(module_ids) + 1)]
    shuffled = module_ids[:]
    rng.shuffle(shuffled)
    pair_of = dict(zip(shuffled, pair_ids))

    for old in PACKET_DIR.glob("P[0-9][0-9]"):
        shutil.rmtree(old)
    PANEL_DIR.mkdir(parents=True, exist_ok=True)
    PACKET_DIR.mkdir(parents=True, exist_ok=True)

    manifest, key = [], []
    for mod_id in module_ids:
        e = modules[mod_id]
        simple = e["target_class"].rsplit(".", 1)[-1]
        model = model_of[mod_id]
        pid = pair_of[mod_id]

        v1 = RAW_DIR / e["project"] / f"{simple}.java"
        v2s = v2_files(model, e["project"], simple)

        pdir = PACKET_DIR / pid
        (pdir / "V1_legacy").mkdir(parents=True)
        (pdir / "V2_refactored").mkdir(parents=True)
        shutil.copy2(v1, pdir / "V1_legacy" / v1.name)
        for f in v2s:
            shutil.copy2(f, pdir / "V2_refactored" / f.name)
        diff = unified_diff(v1, v2s)
        (pdir / "changes.diff").write_text(diff, encoding="utf-8", newline="\n")

        v1_lines = len(v1.read_text(encoding="utf-8", errors="ignore").splitlines())
        diff_lines = sum(1 for ln in diff.splitlines() if ln[:1] in "+-" and ln[:3] not in ("+++", "---"))
        manifest.append([pid, e["project"], e["target_class"], v1_lines, diff_lines, len(v2s)])
        key.append([pid, mod_id, e["project"], e["target_class"], model])

    manifest.sort()
    key.sort()
    with (PANEL_DIR / "panel_manifest.csv").open("w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, lineterminator="\n")
        w.writerow(["pair_id", "project", "target_class", "v1_loc", "changed_lines", "v2_file_count"])
        w.writerows(manifest)
    with (PANEL_DIR / "UNBLINDING_KEY.csv").open("w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, lineterminator="\n")
        w.writerow(["pair_id", "module_id", "project", "target_class", "model"])
        w.writerows(key)

    with (PACKET_DIR / "review_orders.csv").open("w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, lineterminator="\n")
        w.writerow(["reviewer_id", "position", "pair_id"])
        for r in REVIEWERS:
            order = sorted(pair_ids)
            random.Random(f"{SEED}-{r}").shuffle(order)
            for pos, pid in enumerate(order, 1):
                w.writerow([r, pos, pid])

    counts = {}
    for m in model_of.values():
        counts[m] = counts.get(m, 0) + 1
    print(f"Panel: {len(module_ids)} pairs, seed {SEED}, per-model counts {counts}")


if __name__ == "__main__":
    main()
