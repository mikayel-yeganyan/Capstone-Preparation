"""Full 48-pair pool: upstream-oracle outcome (relative to V1) vs pipeline verdict.

Inputs (read only):
  oracle_private/ground_truth.csv            from scripts/run_ground_truth.sh
  oracle_private/build/<mod>/<variant>_run.log  JUnit console logs (failing test names)
  results/pipeline_summary.csv                from scripts/run_all.sh
  analysis/pool48_attribution.csv             hand audit of why the pipeline flagged
                                              each oracle-confirmed regression
Outputs (analysis/stats/):
  pool48_per_pair.csv, pool48_by_model.csv, POOL48.md
and, if matplotlib is available, analysis/figures/fig_*.png / .pdf

Oracle outcome per pair (V2 judged against V1, never against an absolute 0):
  REGRESSION      a test that passes on V1 fails on V2 (or disappears)
  CLEAN           same failing set as V1
  V2_NO_COMPILE   the refactored class does not compile
  NO_ORACLE       the upstream test file does not compile against V1 (M03)
Run:  python analysis/oracle_vs_pipeline.py
      (not -I: matplotlib may live in the user site-packages, which -I hides)
"""
import csv
import pathlib
import re
from collections import Counter, defaultdict

ROOT = pathlib.Path(__file__).resolve().parent.parent
GT = ROOT / "oracle_private" / "ground_truth.csv"
LOGS = ROOT / "oracle_private" / "build"
PIPE = ROOT / "results" / "pipeline_summary.csv"
ATTR = ROOT / "analysis" / "pool48_attribution.csv"
OUT = ROOT / "analysis" / "stats"
FIG = ROOT / "analysis" / "figures"
MODELS = ["chatGPT", "claude", "deepseek", "gemini"]

FAIL_RE = re.compile(r"^  JUnit (?:Jupiter|Vintage):(.+)$")


def failing_tests(mod, variant):
    """Failing test ids and their first '=>' line, from the console log."""
    lines = (LOGS / mod / f"{variant}_run.log").read_text(errors="replace").splitlines()
    out, cur = {}, None
    for ln in lines:
        m = FAIL_RE.match(ln)
        if m:
            cur = m.group(1).strip()
            out[cur] = ""
        elif cur and ln.strip().startswith("=>") and not out[cur]:
            out[cur] = ln.strip()[2:].strip()
    return out


def load_csv(p):
    with p.open(newline="") as f:
        return list(csv.DictReader(f))


def main():
    gt = {(r["module_id"], r["variant"]): r for r in load_csv(GT)}
    pipe = {(r["module_id"], r["model"]): r for r in load_csv(PIPE)}
    attr = {(r["module_id"], r["model"]): r for r in load_csv(ATTR)} if ATTR.exists() else {}
    mods = sorted({m for m, _ in gt})

    rows = []
    for mod in mods:
        v1 = gt[(mod, "v1")]
        v1_fail = failing_tests(mod, "v1") if v1["compiles"] == "yes" else None
        for model in MODELS:
            g = gt[(mod, f"v2_{model}")]
            p = pipe[(mod, model)]
            new, msg = [], ""
            if v1["compiles"] != "yes" or g["notes"] == "oracle_test_compile_failed":
                oracle = "NO_ORACLE"
            elif g["compiles"] != "yes":
                oracle = "V2_NO_COMPILE"
            else:
                v2_fail = failing_tests(mod, f"v2_{model}")
                new = sorted(set(v2_fail) - set(v1_fail))
                gone = int(v1["tests_found"]) - int(g["tests_found"])
                oracle = "REGRESSION" if new or gone > 0 else "CLEAN"
                msg = "; ".join(f"{t} => {v2_fail[t]}" for t in new)
            verdict = int(p["verdict"])
            if verdict == 2:
                score = "ERROR"
            elif oracle in ("REGRESSION", "V2_NO_COMPILE"):
                score = "TP" if verdict == 1 else "FN"
            elif oracle == "CLEAN":
                score = "FP" if verdict == 1 else "TN"
            else:
                score = "UNSCORED"
            a = attr.get((mod, model), {})
            rows.append({
                "module_id": mod, "model": model, "target_class": g["target_class"].rsplit(".", 1)[-1],
                "v1_failed": v1["tests_failed"], "v2_failed": g["tests_failed"],
                "new_failures": len(new), "oracle_outcome": oracle,
                "pipeline_verdict": verdict, "pipeline_vs_oracle": score,
                "flag_attributed": a.get("attributed", ""),
                "attribution_note": a.get("note", ""),
                "new_failure_detail": msg,
            })

    OUT.mkdir(parents=True, exist_ok=True)
    with (OUT / "pool48_per_pair.csv").open("w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0]), lineterminator="\n")
        w.writeheader()
        w.writerows(rows)

    by_model = []
    for model in MODELS + ["ALL"]:
        rs = [r for r in rows if model in ("ALL", r["model"])]
        oc = Counter(r["oracle_outcome"] for r in rs)
        sc = Counter(r["pipeline_vs_oracle"] for r in rs)
        judged = oc["REGRESSION"] + oc["CLEAN"] + oc["V2_NO_COMPILE"]
        by_model.append({
            "model": model, "pairs": len(rs),
            "oracle_judged": judged,
            "regression": oc["REGRESSION"], "v2_no_compile": oc["V2_NO_COMPILE"],
            "clean": oc["CLEAN"], "no_oracle": oc["NO_ORACLE"],
            "pipe_TP": sc["TP"], "pipe_FN": sc["FN"], "pipe_FP": sc["FP"], "pipe_TN": sc["TN"],
            "pipe_ERROR": sc["ERROR"], "pipe_UNSCORED": sc["UNSCORED"],
        })
    with (OUT / "pool48_by_model.csv").open("w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(by_model[0]), lineterminator="\n")
        w.writeheader()
        w.writerows(by_model)

    write_md(rows, by_model)
    try:
        make_figures(rows, by_model)
    except ImportError:
        print("matplotlib not installed: figures skipped")
    print(f"wrote {OUT / 'POOL48.md'}")


def write_md(rows, by_model):
    L = ["# Full pool: upstream oracle vs pipeline (48 pairs)", "",
         "Generated by `analysis/oracle_vs_pipeline.py`. Unit: one (class, model) refactoring pair; "
         "12 classes x 4 models = 48 pairs.", "",
         "Oracle outcome is judged **relative to V1**: a pair is a regression when an upstream test "
         "that passes on V1 fails on V2. Absolute failure counts are not used, because V1 itself "
         "fails 1-8 upstream tests in M04, M05 and M08 (missing resource files and similar).", "",
         "The upstream suites are a partial oracle: they miss the two panel regressions that were "
         "confirmed by hand-made witnesses (M01 deepseek, M03 deepseek; see REGRESSION_CODING.md). "
         "So `CLEAN` here means \"no upstream test detects a change\", not \"behaviour preserved\".", "",
         "## Per model", "",
         "| Model | Pairs | Oracle-judged | Regression | V2 does not compile | Clean | No oracle | "
         "Pipeline TP | FN | FP | TN | Error | Unscored |",
         "|---|---|---|---|---|---|---|---|---|---|---|---|---|"]
    for b in by_model:
        L.append("| {model} | {pairs} | {oracle_judged} | {regression} | {v2_no_compile} | {clean} | "
                 "{no_oracle} | {pipe_TP} | {pipe_FN} | {pipe_FP} | {pipe_TN} | {pipe_ERROR} | "
                 "{pipe_UNSCORED} |".format(**b))
    L += ["", "Pipeline scoring: verdict 1 on a regression or non-compiling V2 = TP, verdict 0 = FN; "
          "verdict 1 on a clean pair = FP, 0 = TN; verdict 2 = Error; pairs without an oracle are "
          "unscored. A TP counts the verdict only, not whether the flag was caused by the "
          "regression; see the attribution column below.", "",
          "## Pairs with an oracle-confirmed problem", "",
          "| Module | Class | Model | V1 failed | V2 failed | New failures | Pipeline verdict | "
          "Score | Flag caused by the regression? |",
          "|---|---|---|---|---|---|---|---|---|"]
    for r in rows:
        if r["oracle_outcome"] in ("REGRESSION", "V2_NO_COMPILE"):
            L.append(f"| {r['module_id']} | {r['target_class']} | {r['model']} | {r['v1_failed']} | "
                     f"{r['v2_failed']} | {r['new_failures'] if r['oracle_outcome'] == 'REGRESSION' else 'does not compile'} | "
                     f"{r['pipeline_verdict']} | {r['pipeline_vs_oracle']} | "
                     f"{r['flag_attributed'] or '-'} {('(' + r['attribution_note'] + ')') if r['attribution_note'] else ''} |")
    L += ["", "## New failing upstream tests", ""]
    for r in rows:
        if r["new_failure_detail"]:
            L.append(f"- **{r['module_id']} {r['model']}**")
            for d in r["new_failure_detail"].split("; "):
                L.append(f"  - `{d[:220]}`")
    L += ["", "## Pairs without an oracle verdict", "",
          "- M03 (IOUtils), all 4 models: the upstream `IOUtilsTest` does not compile against the "
          "pinned V1, so no oracle verdict exists. M03 deepseek is a confirmed regression from the "
          "panel's witness test (P10), not from this oracle.", ""]
    (OUT / "POOL48.md").write_text("\n".join(L), encoding="utf-8")


def make_figures(rows, by_model):
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    FIG.mkdir(parents=True, exist_ok=True)
    plt.rcParams.update({"font.size": 9, "axes.spines.top": False, "axes.spines.right": False})

    # Fig A: oracle outcome per model (stacked counts of the 12 pairs per model)
    cats = [("regression", "Regression (new upstream failure)", "#c0392b"),
            ("v2_no_compile", "V2 does not compile", "#e67e22"),
            ("clean", "No upstream test detects a change", "#95a5a6"),
            ("no_oracle", "No oracle (test file does not compile)", "#dfe4e8")]
    bm = [b for b in by_model if b["model"] != "ALL"]
    fig, ax = plt.subplots(figsize=(3.4, 2.4))
    left = [0] * len(bm)
    for key, label, col in cats:
        vals = [b[key] for b in bm]
        ax.barh([b["model"] for b in bm], vals, left=left, color=col, label=label,
                edgecolor="white", linewidth=0.6)
        for i, v in enumerate(vals):
            if v and key != "clean":
                ax.text(left[i] + v / 2, i, str(v), ha="center", va="center", fontsize=8)
        left = [l + v for l, v in zip(left, vals)]
    ax.set_xlabel("Refactoring pairs (12 per model)")
    ax.set_xlim(0, 12)
    ax.invert_yaxis()
    ax.legend(fontsize=7, frameon=False, loc="upper center", bbox_to_anchor=(0.45, -0.28), ncol=1)
    fig.savefig(FIG / "fig_oracle_by_model.png", dpi=300, bbox_inches="tight")
    fig.savefig(FIG / "fig_oracle_by_model.pdf", bbox_inches="tight")
    plt.close(fig)

    # Fig B: pipeline verdict vs oracle outcome, 48 pairs (count matrix)
    o_order = ["REGRESSION", "V2_NO_COMPILE", "CLEAN", "NO_ORACLE"]
    o_lab = ["Regression", "V2 no compile", "Clean", "No oracle"]
    v_order = [1, 0, 2]
    v_lab = ["Flagged\n(1)", "Clean\n(0)", "Error\n(2)"]
    M = [[sum(1 for r in rows if r["oracle_outcome"] == o and r["pipeline_verdict"] == v)
          for v in v_order] for o in o_order]
    fig, ax = plt.subplots(figsize=(3.4, 2.3))
    ax.imshow(M, cmap="Greys", vmin=0, vmax=max(max(r) for r in M) * 1.6)
    for i, row in enumerate(M):
        for j, n in enumerate(row):
            ax.text(j, i, str(n), ha="center", va="center", fontsize=10,
                    color="black")
    ax.set_xticks(range(3), v_lab)
    ax.set_yticks(range(4), o_lab)
    ax.set_xlabel("Pipeline verdict")
    ax.set_ylabel("Upstream oracle (vs V1)")
    ax.tick_params(length=0)
    for s in ax.spines.values():
        s.set_visible(False)
    fig.savefig(FIG / "fig_pipeline_vs_oracle.png", dpi=300, bbox_inches="tight")
    fig.savefig(FIG / "fig_pipeline_vs_oracle.pdf", bbox_inches="tight")
    plt.close(fig)


if __name__ == "__main__":
    main()
