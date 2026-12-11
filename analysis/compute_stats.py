#!/usr/bin/env python3
"""Step 9: statistics on the real N (12 panel pairs, 2 reviewers, 1 pipeline).

Small-sample methods only:
  * per-detector confusion matrix, sensitivity/specificity/FNR/FPR with exact Clopper-Pearson 95% CIs
  * exact McNemar tests (binomial on discordant pairs) for paired per-pair correctness
  * Cohen's kappa and raw agreement between reviewers
  * localisation of true positives, and descriptive effort/confidence figures

Inputs:
  human_review/responses/*.csv            reviewer responses
  human_review/panel/UNBLINDING_KEY.csv   pair -> (module, model)
  analysis/regression_coding.csv          ground truth + audited pipeline outcome per pair
  results/pipeline_summary.csv            pipeline verdict per (module, model)

Outputs: analysis/stats/detector_metrics.csv, analysis/stats/mcnemar.csv, analysis/stats/per_pair.csv,
         analysis/stats/STATS.md

Usage: python3 -I analysis/compute_stats.py [--responses GLOB]   (default: all CSVs in human_review/responses)
"""

import argparse
import csv
import glob
import math
import statistics
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "analysis" / "stats"

# Where each confirmed regression sits in the V2 file the reviewers saw (human_review/packet/<pair>/V2_refactored/).
# A true positive is "located" if the reviewer's suspected range contains this line.
DEFECT_LINE = {
    "P03": ("ObservableInputStream.java", 323),  # notifyRead: `else if (result > 0)` applied to single-byte value
    "P05": ("ByteOrderMark.java", 163),          # equals: `getClass() != obj.getClass()`
    "P10": ("IOUtils.java", 2522),               # SCRATCH_BYTE_SUPPLIER: scratch released by try-with-resources
}


# ---------------------------------------------------------------- exact statistics
def binom_cdf(k: int, n: int, p: float) -> float:
    if k < 0:
        return 0.0
    return sum(math.comb(n, i) * p**i * (1 - p) ** (n - i) for i in range(0, min(k, n) + 1))


def clopper_pearson(x: int, n: int, alpha: float = 0.05):
    """Exact two-sided CI for a binomial proportion, by bisection on the binomial CDF."""
    if n == 0:
        return (float("nan"), float("nan"))

    # lower bound: smallest p with P(X >= x | p) >= alpha/2  ->  P(X >= x) increases with p
    if x == 0:
        lower = 0.0
    else:
        lo, hi = 0.0, 1.0
        for _ in range(100):
            mid = (lo + hi) / 2
            if 1 - binom_cdf(x - 1, n, mid) < alpha / 2:
                lo = mid
            else:
                hi = mid
        lower = (lo + hi) / 2
    # upper bound: largest p with P(X <= x | p) >= alpha/2  ->  P(X <= x) decreases with p
    if x == n:
        upper = 1.0
    else:
        lo, hi = 0.0, 1.0
        for _ in range(100):
            mid = (lo + hi) / 2
            if binom_cdf(x, n, mid) > alpha / 2:
                lo = mid
            else:
                hi = mid
        upper = (lo + hi) / 2
    return (lower, upper)


def exact_mcnemar(b: int, c: int) -> float:
    """Two-sided exact McNemar p-value: binomial test of b vs c discordant pairs at p = 0.5."""
    n = b + c
    if n == 0:
        return 1.0
    return min(1.0, 2 * binom_cdf(min(b, c), n, 0.5))


def cohen_kappa(a: list, b: list):
    n = len(a)
    po = sum(x == y for x, y in zip(a, b)) / n
    cats = set(a) | set(b)
    pe = sum((a.count(k) / n) * (b.count(k) / n) for k in cats)
    kappa = float("nan") if pe == 1 else (po - pe) / (1 - pe)
    return po, kappa


# ---------------------------------------------------------------- data loading
def read_csv(path: Path) -> list[dict]:
    with open(path, encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def in_range(spec: str, line: int) -> bool:
    for part in (spec or "").replace(" ", "").split(";"):
        if "-" in part:
            a, b = part.split("-", 1)
            if a.isdigit() and b.isdigit() and int(a) <= line <= int(b):
                return True
        elif part.isdigit() and int(part) == line:
            return True
    return False


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--responses", default=str(ROOT / "human_review" / "responses" / "*.csv"))
    args = ap.parse_args()

    coding = {r["pair_id"]: r for r in read_csv(ROOT / "analysis" / "regression_coding.csv")}
    key = {r["pair_id"]: r for r in read_csv(ROOT / "human_review" / "panel" / "UNBLINDING_KEY.csv")}
    summary = {(r["module_id"], r["model"]): r for r in read_csv(ROOT / "results" / "pipeline_summary.csv")}
    pairs = sorted(coding)
    truth = {p: coding[p]["ground_truth"] == "REGRESSION" for p in pairs}

    response_files = sorted(glob.glob(args.responses))

    reviewers: dict[str, dict[str, dict]] = {}
    for f in response_files:
        for r in read_csv(Path(f)):
            reviewers.setdefault(r["reviewer_id"], {})[r["pair_id"]] = r

    # detectors: name -> {pair: True (flag) / False (pass) / None (no result)}
    detectors: dict[str, dict[str, bool | None]] = {}
    for rid, rows in sorted(reviewers.items()):
        detectors[rid] = {p: (rows[p]["verdict"] == "REGRESSION") if p in rows else None for p in pairs}
    if len(reviewers) >= 2:
        detectors["Reviewers (any)"] = {
            p: any(detectors[r][p] for r in reviewers if detectors[r][p] is not None) for p in pairs
        }
    pipe_verdict = {}
    for p in pairs:
        row = summary.get((key[p]["module_id"], key[p]["model"]))
        v = row["verdict"] if row else "2"
        pipe_verdict[p] = None if v == "2" else v == "1"
    detectors["Pipeline (verdict)"] = pipe_verdict
    # attributed: a flag on a regression only counts if the audit traced it to the regression itself
    detectors["Pipeline (attributed)"] = {
        p: (None if pipe_verdict[p] is None
            else pipe_verdict[p] and not (truth[p] and coding[p]["pipeline_outcome"] == "FLAG_WRONG_REASON"))
        for p in pairs
    }

    OUT.mkdir(parents=True, exist_ok=True)

    # ---- 1. per-detector metrics
    metrics = []
    for name, d in detectors.items():
        tp = sum(1 for p in pairs if d[p] is True and truth[p])
        fn = sum(1 for p in pairs if d[p] is False and truth[p])
        fp = sum(1 for p in pairs if d[p] is True and not truth[p])
        tn = sum(1 for p in pairs if d[p] is False and not truth[p])
        na = sum(1 for p in pairs if d[p] is None)
        sens_ci = clopper_pearson(tp, tp + fn)
        fpr_ci = clopper_pearson(fp, fp + tn)
        metrics.append({
            "detector": name, "TP": tp, "FN": fn, "FP": fp, "TN": tn, "no_result": na,
            "sensitivity": f"{tp}/{tp + fn}", "sens_ci95": f"{sens_ci[0]:.2f}-{sens_ci[1]:.2f}",
            "FNR": f"{fn}/{tp + fn}",
            "FPR": f"{fp}/{fp + tn}", "fpr_ci95": f"{fpr_ci[0]:.2f}-{fpr_ci[1]:.2f}",
            "accuracy": f"{tp + tn}/{tp + tn + fp + fn}",
        })
    with open(OUT / "detector_metrics.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(metrics[0]))
        w.writeheader()
        w.writerows(metrics)

    # ---- 2. exact McNemar on per-pair correctness
    def correct(d, p):
        return None if d[p] is None else d[p] == truth[p]

    comparisons = []
    names = list(detectors)
    wanted = [(r, "Pipeline (verdict)") for r in reviewers] + [(r, "Pipeline (attributed)") for r in reviewers]
    if "Reviewers (any)" in detectors:
        wanted += [("Reviewers (any)", "Pipeline (verdict)"), ("Reviewers (any)", "Pipeline (attributed)")]
    rids = sorted(reviewers)
    wanted += [(rids[i], rids[j]) for i in range(len(rids)) for j in range(i + 1, len(rids))]
    for a, b in wanted:
        both = [p for p in pairs if correct(detectors[a], p) is not None and correct(detectors[b], p) is not None]
        n11 = sum(correct(detectors[a], p) and correct(detectors[b], p) for p in both)
        n10 = sum(correct(detectors[a], p) and not correct(detectors[b], p) for p in both)
        n01 = sum(not correct(detectors[a], p) and correct(detectors[b], p) for p in both)
        n00 = sum(not correct(detectors[a], p) and not correct(detectors[b], p) for p in both)
        comparisons.append({
            "A": a, "B": b, "pairs": len(both), "both_correct": n11, "only_A_correct": n10,
            "only_B_correct": n01, "both_wrong": n00, "exact_p_two_sided": f"{exact_mcnemar(n10, n01):.3f}",
            "min_attainable_p": f"{exact_mcnemar(n10 + n01, 0):.3f}",
        })
    with open(OUT / "mcnemar.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(comparisons[0]))
        w.writeheader()
        w.writerows(comparisons)

    # ---- 3. agreement between reviewers
    agreement = None
    if len(rids) >= 2:
        a = [detectors[rids[0]][p] for p in pairs]
        b = [detectors[rids[1]][p] for p in pairs]
        agreement = cohen_kappa(a, b)

    # ---- 4. localisation + effort
    per_pair = []
    loc = {}
    effort = {}
    for rid in rids:
        rows = reviewers[rid]
        hits = [p for p in pairs if truth[p] and detectors[rid][p]]
        located = [p for p in hits if in_range(rows[p]["suspected_lines"], DEFECT_LINE[p][1])
                   and rows[p]["suspected_file"] == DEFECT_LINE[p][0]]
        loc[rid] = (len(located), len(hits))
        mins = [float(rows[p]["minutes"]) for p in pairs if p in rows]
        conf_ok = [int(rows[p]["confidence"]) for p in pairs if p in rows and detectors[rid][p] == truth[p]]
        conf_bad = [int(rows[p]["confidence"]) for p in pairs if p in rows and detectors[rid][p] != truth[p]]
        effort[rid] = {
            "total_min": sum(mins), "median_min": statistics.median(mins), "min": min(mins), "max": max(mins),
            "q1": statistics.quantiles(mins, n=4)[0], "q3": statistics.quantiles(mins, n=4)[2],
            "conf_correct": statistics.median(conf_ok) if conf_ok else float("nan"), "n_correct": len(conf_ok),
            "conf_wrong": statistics.median(conf_bad) if conf_bad else float("nan"), "n_wrong": len(conf_bad),
        }
    pipe_secs = []
    for p in pairs:
        row = summary.get((key[p]["module_id"], key[p]["model"]))
        pipe_secs.append(float(row["runtime_sec"]) if row else float("nan"))
        per_pair.append({
            "pair_id": p, "class": key[p]["target_class"].rsplit(".", 1)[-1], "model": key[p]["model"],
            "truth": "REGRESSION" if truth[p] else "clean",
            **{f"{n}": ("NA" if detectors[n][p] is None else ("flag" if detectors[n][p] else "pass")) for n in names},
            **{f"{rid}_minutes": reviewers[rid][p]["minutes"] if p in reviewers[rid] else "" for rid in rids},
            **{f"{rid}_confidence": reviewers[rid][p]["confidence"] if p in reviewers[rid] else "" for rid in rids},
            "pipeline_sec": row["runtime_sec"] if row else "",
        })
    with open(OUT / "per_pair.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(per_pair[0]))
        w.writeheader()
        w.writerows(per_pair)

    # ---- report
    L = []
    L.append("# Step 9 statistics: panel of 12 pairs")
    L.append("")
    L.append(f"Generated by `analysis/compute_stats.py` from {len(response_files)} response file(s). "
             f"Ground truth: {sum(truth.values())} regressions, {len(pairs) - sum(truth.values())} clean pairs "
             "(`analysis/regression_coding.csv`).")
    L.append("Pipeline verdicts come from the fixed pipeline (`results/pipeline_summary.csv`).")
    L.append("")
    L.append("**Why exact methods:** with 3 positives and 9 negatives, normal-approximation tests and CIs are invalid. "
             "Every interval below is an exact Clopper-Pearson interval, and every test is an exact binomial McNemar test.")
    L.append("")
    L.append("## Detection performance")
    L.append("")
    L.append("| Detector | TP | FN | FP | TN | No result | Sensitivity (95% CI) | FPR (95% CI) | Accuracy |")
    L.append("|---|---|---|---|---|---|---|---|---|")
    for m in metrics:
        L.append(f"| {m['detector']} | {m['TP']} | {m['FN']} | {m['FP']} | {m['TN']} | {m['no_result']} | "
                 f"{m['sensitivity']} ({m['sens_ci95']}) | {m['FPR']} ({m['fpr_ci95']}) | {m['accuracy']} |")
    L.append("")
    L.append("- **Pipeline (verdict)** is what a user of the tool sees: verdict 1 counts as a flag.")
    L.append("- **Pipeline (attributed)** counts a flag on a regression only if the audit traced it to that regression "
             "(`analysis/audits/PIPELINE_FLAGS_POSTFIX.md`).")
    L.append("- A pipeline error (verdict 2) has no result and is excluded from that detector's rates.")
    L.append("")
    L.append("## Paired comparisons (exact McNemar on per-pair correctness)")
    L.append("")
    L.append("| A | B | Pairs | Both right | Only A right | Only B right | Both wrong | Exact p | Smallest p possible |")
    L.append("|---|---|---|---|---|---|---|---|---|")
    for c in comparisons:
        L.append(f"| {c['A']} | {c['B']} | {c['pairs']} | {c['both_correct']} | {c['only_A_correct']} | "
                 f"{c['only_B_correct']} | {c['both_wrong']} | {c['exact_p_two_sided']} | {c['min_attainable_p']} |")
    L.append("")
    L.append("\"Smallest p possible\" is the p-value if every discordant pair had gone the same way. When it is above 0.05, "
             "the comparison cannot reach significance at this N whatever the outcome. That is a power limit, "
             "not evidence of no difference.")
    L.append("")
    if agreement:
        L.append("## Agreement between reviewers")
        L.append("")
        L.append(f"{rids[0]} vs {rids[1]} on all {len(pairs)} pairs: raw agreement {agreement[0]:.2f}, "
                 f"Cohen's kappa {agreement[1]:.2f}.")
        L.append("Kappa is unstable when one category is rare (here, 3 regressions out of 12), so report it alongside "
                 "the raw agreement.")
        L.append("")
    L.append("## Localisation and effort (descriptive)")
    L.append("")
    L.append("| Reviewer | TPs located (range contains defect line) | Total minutes | Median min/pair (IQR) | Range | "
             "Median confidence when right (n) | when wrong (n) |")
    L.append("|---|---|---|---|---|---|---|")
    for rid in rids:
        e = effort[rid]
        L.append(f"| {rid} | {loc[rid][0]}/{loc[rid][1]} | {e['total_min']:.0f} | {e['median_min']:.1f} "
                 f"({e['q1']:.1f}-{e['q3']:.1f}) | {e['min']:.0f}-{e['max']:.0f} | {e['conf_correct']} ({e['n_correct']}) | "
                 f"{e['conf_wrong']} ({e['n_wrong']}) |")
    valid = [s for s in pipe_secs if not math.isnan(s)]
    L.append("")
    L.append(f"Pipeline wall-clock per pair: median {statistics.median(valid) / 60:.1f} min, range "
             f"{min(valid) / 60:.1f}-{max(valid) / 60:.1f} min ({len(valid)} pairs with a runtime). It runs unattended. "
             "The runtime includes a failed run where one occurred, and it excludes EvoSuite test generation (search budget "
             "120 s per module), because the re-run reused the tests generated in the first run.")
    L.append("")
    L.append("Per-pair outcomes: `analysis/stats/per_pair.csv`. Machine-readable tables: `detector_metrics.csv`, `mcnemar.csv`.")
    (OUT / "STATS.md").write_text("\n".join(L) + "\n", encoding="utf-8")
    print("\n".join(L))


if __name__ == "__main__":
    main()
