# Assignment 9: Preliminary Study Submission

**Generated Tests and Dynamic Invariants versus Manual Review for Verifying LLM-Refactored Java: A Preliminary Study.** Capstone Preparation, Assignment 9. Study period: November 20 – December 11, 2026.

## Where to start

| What | Where |
| :--- | :--- |
| Short paper (Deliverable 2, IEEE format) | `deliverables/Paper_Preliminary_Study_IEEE.docx` |
| Preliminary study results package (Deliverable 1) | `deliverables/Deliverable1_Preliminary_Results_Package.docx` |
| Thesis continuation plan (Deliverable 3) | `deliverables/Deliverable3_Thesis_Continuation_Plan.docx` |
| Every deviation from the Assignment 8 protocol (D1–D16) | `PROTOCOL_CHANGES.md` |
| How the experiment was executed and how to re-run it | This README, sections 1–10 below |

## What this submission contains, and what was left out

This folder is a clean copy of the research project with the artifacts needed to understand or reproduce the study:
* **Inputs:** V1 sources, the LLM prompt, the V2 refactorings with each model's own change summary (`refactored/<model>/<project>/Meta/`) and model notes (`model.txt`).
* **Treatment:** pipeline scripts and the EvoSuite tests that the reported run used.
* **Ground truth:** the upstream test files actually run and their logs, plus the witnesses.
* **Baseline:** the review packet, instructions, form, seeded orders, panel key and the anonymised responses of the two analysed reviewers.
* **Evidence:** all results tables and per-pair logs, audits, coding and statistics.

Left out, because they are third-party or can be regenerated:

| Not included | Why / how to get it |
| :--- | :--- |
| `lib/` (≈ 294 MB of third-party JARs) | Public tools at fixed versions; see `lib/README.md` for the exact list |
| `build/` (compiled classes) | Recreated by `run_single.sh` (step 1) and `run_ground_truth.sh` |
| `results/**/*.dtrace.gz`, `*.inv.gz` (≈ 90 MB) | Daikon traces and invariant files; recreated by `run_all.sh`. The human-readable outputs (`inv_check.log`, `junit_*.log`, `junit_diff.csv`, `daikon_v1.log`) are included |
| Full first (invalid) pipeline run | Only its summary is kept, `results_prefix_2026-12-11/pipeline_summary.csv`; why it is invalid is in `PROTOCOL_CHANGES.md` D8. `analysis/bucket_pipeline_failures.py` read its logs; its output `analysis/pipeline_failure_buckets.csv` is kept |
| Compiled oracle helpers, oracle build folders | Only the oracle run/compile logs (`oracle_private/build/**/*.log`) are kept; everything else is recreated by `run_ground_truth.sh` |
| Reviewer identities, consent records | No identities were recorded; consent was informal (D15) |
| LLM chat transcripts | Not kept; the exact V2 files and the models' change summaries are included (D3) |

Run everything from this folder as the project root. The analysis step (section 10) runs with Python alone and reproduces every number in the paper. The pipeline, oracle and witnesses need WSL2/Linux with JDK 8 and JDK 17, and `lib/` populated as listed in `lib/README.md`.

---

# Differential Behavioral Regression Verification Pipeline (Java 8 → Java 17)

An automated, test-independent differential verification pipeline that detects **silent behavioral regressions** in LLM-refactored Java code without relying on pre-existing developer unit tests.

Given a legacy Java 8 implementation ($V_1$) and an LLM-modernized Java 17 counterpart ($V_2$), the pipeline:
1. Synthesizes a high-branch-coverage regression test suite directly from $V_1$ using **EvoSuite 1.2.0** (on JDK 8).
2. Replays the identical test suite across both $V_1$ and $V_2$ inside isolated **JDK 17** processes instrumented with **Daikon 5.9.0 (Chicory)** to capture runtime execution traces and state transitions.
3. Infers dynamic behavioral invariants on $V_1$ (`daikon.Daikon`) and checks whether $V_2$ violates any inferred invariants (`daikon.tools.InvariantChecker`) or JUnit assertions.

---

## 1. Repository & Directory Structure

```text
submitable/
├── README.md                          # This guide
├── PROTOCOL_CHANGES.md                # Deviations from Assignment 8 (Deliverable 1.2, full version)
├── deliverables/                      # Paper, results package, continuation plan
├── results_rerun_2026-12-11.log       # Console log of the reported (post-fix) pipeline run
├── modules.csv                        # Auto-generated manifest of (module_id, project, model, target_class)
├── rawModules/                        # Original legacy Java 8 source files (V1)
│   ├── commons.io/
│   │   ├── ByteOrderMark.java
│   │   └── ...
│   └── commons.lang3/
│       └── ...
├── prompts/refactor_prompt.txt        # The prompt given to every LLM
├── refactored/                        # LLM-generated Java 17 refactored files (V2)
│   ├── chatGPT/
│   │   ├── commons.io/
│   │   └── commons.lang3/
│   ├── claude/
│   ├── deepseek/
│   └── gemini/
├── lib/                               # External tools (NOT included: populate per lib/README.md)
│   ├── daikon-5.9.0/                  # Must contain daikon.jar
│   ├── evosuite-1.2.0.jar
│   ├── evosuite-standalone-runtime-1.2.0.jar
│   ├── junit-4.13.2.jar
│   ├── hamcrest-core-1.3.jar
│   ├── commons-io-2.23.0-20261206.140940-238.jar
│   ├── commons-lang3-3.22.0.jar
│   └── oracle/                        # JUnit 5 console + test deps, used only by the oracle (section 8)
├── scripts/
│   ├── generate_modules.py            # Scans rawModules/ and refactored/ to build modules.csv
│   ├── run_single.sh                  # Runs the 5-step pipeline for a single (module, model) pair
│   ├── run_all.sh                     # Sequential batch runner across modules and models
│   ├── compare_junit.py               # Step 5 helper: V1-vs-V2 JUnit failure comparison
│   ├── run_ground_truth.sh            # Upstream-test oracle over all 48 pairs (section 8)
│   └── sample_panel.py                # Seeded 12-pair review panel (section 9)
├── evosuite_tests/                    # Cached EvoSuite JUnit tests generated on V1 (shared across models)
│   └── M01/
├── build/                             # Compiled .class artifacts (NOT included: created by the scripts)
├── results/                           # Output logs and master summary
│   ├── pipeline_summary.csv           # Master results table across all runs
│   └── <model>/<module_id>/           # Per-run logs (.dtrace.gz / .inv.gz not included: regenerated)
├── results_prefix_2026-12-11/         # Summary of the invalid first run, before the fixes (PROTOCOL_CHANGES.md, D8)
├── oracle_private/                    # Ground truth; never shown to the pipeline or reviewers
│   ├── PROVENANCE.md, ground_truth.csv
│   ├── tests/, support_src/           # Upstream test files and helpers actually compiled and run
│   └── build/<module>/*.log           # Oracle compile and run logs
├── human_review/                      # Manual-review baseline (section 9)
└── analysis/                          # Ground-truth coding, audits, statistics, figures (section 10)
```

---

## 2. Environment & Prerequisites

### Operating System & Runtime Tools
* **OS:** Linux or Windows Subsystem for Linux (**WSL2** recommended).
  > **Performance Note (WSL2):** The pipeline automatically streams Chicory traces to `/tmp` (native Linux filesystem) before moving compressed `.dtrace.gz` files into `results/` on `/mnt/c` to avoid Windows filesystem lock stalls.
* **Dual-JDK Setup:** Both JDK 8 and JDK 17 must be installed at the standard Ubuntu/Debian OpenJDK paths:
  * **JDK 8** (`/usr/lib/jvm/java-8-openjdk-amd64/bin`): Used to compile $V_1$ and run EvoSuite 1.2.0 test generation.
  * **JDK 17** (`/usr/lib/jvm/java-17-openjdk-amd64/bin`): Used to compile $V_2$, execute JUnit baselines, and run Daikon Chicory/InvariantChecker.
* **Python 3 (`>= 3.8`):** Used by `generate_modules.py` and automatic test-sanitization helpers in `run_single.sh`.

Install required system packages on Ubuntu/WSL:
```bash
sudo apt update
sudo apt install -y openjdk-8-jdk openjdk-17-jdk python3 curl
```

### Required JAR Dependencies (`lib/`)
Ensure the `lib/` directory contains the exact tool and library versions below:

| File / Folder | Version | Purpose |
| :--- | :--- | :--- |
| `lib/daikon-5.9.0/daikon.jar` | 5.9.0 | Chicory runtime instrumenter, `Daikon` invariant engine, and `InvariantChecker` |
| `lib/evosuite-1.2.0.jar` | 1.2.0 | Search-based test generator (executed under JDK 8) |
| `lib/evosuite-standalone-runtime-1.2.0.jar` | 1.2.0 | Runtime support library for executing EvoSuite-generated JUnit tests |
| `lib/junit-4.13.2.jar` | 4.13.2 | JUnit 4 test runner (`org.junit.runner.JUnitCore`) |
| `lib/hamcrest-core-1.3.jar` | 1.3 | Matcher dependency required by JUnit 4 |
| `lib/commons-io-2.23.0-20261206.140940-238.jar` | 2.23.0-SNAPSHOT | Compile/runtime dependency for `commons.io` target classes |
| `lib/commons-lang3-3.22.0.jar` | 3.22.0 | Compile/runtime dependency for `commons.lang3` target classes |

> **Dependency Version Warning:** The target classes are an untagged snapshot of the upstream default branches (see `oracle_private/PROVENANCE.md`), so they call helpers that only exist in recent releases (e.g., `IOUtils.checkFromIndexSize`). Older versions such as `commons-io-2.11.0.jar` or `commons-lang3-3.14.0.jar` cause Step 1 compilation errors. Keep exactly one `commons-io-*.jar` and one `commons-lang3-*.jar` in `lib/`: every `lib/commons-*.jar` is put on the classpath.

### Timeouts
| Stage | Limit | Where |
| :--- | :--- | :--- |
| EvoSuite search budget | 120 s per class (seed 42) | `run_single.sh`, `-Dsearch_budget` |
| Step 3a baseline JUnit run on $V_1$ | 25 s | `run_single.sh` |
| Each Chicory trace, Daikon and InvariantChecker step | `STEP_TIMEOUT` = 360 s | `run_single.sh` |
| Upstream oracle test run per variant | 90 s | `run_ground_truth.sh` |

---

## 3. Initial Setup & File Preparation

### Step 1: Normalize Line Endings & Permissions
If files were created or edited on Windows, strip `\r` (CRLF) characters and mark the scripts executable:
```bash
sed -i 's/\r$//' scripts/generate_modules.py scripts/run_single.sh scripts/run_all.sh
chmod +x scripts/generate_modules.py scripts/run_single.sh scripts/run_all.sh
```

### Step 2: Generate `modules.csv`
`scripts/generate_modules.py` scans `rawModules/<project>/*.java`, extracts each file's `package` declaration to build its fully qualified class name (`target_class`), assigns deterministic IDs (`M01`, `M02`, ...), and pairs each module with every matching file in `refactored/<model>/<project>/`.

Run the generator manually to inspect the manifest (note that `run_all.sh` also invokes it automatically before every batch):
```bash
python3 scripts/generate_modules.py
cat modules.csv
```

Example `modules.csv` output:
```csv
module_id,project,model,target_class
M01,commons.io,gemini,org.apache.commons.io.ByteOrderMark
M02,commons.io,gemini,org.apache.commons.io.input.CharSequenceInputStream
...
```
* Existing `Mxx` IDs in `modules.csv` are preserved across re-runs so cached test suites in `evosuite_tests/Mxx/` remain aligned with their module IDs.
* If a model directory is missing a refactored `.java` file, `generate_modules.py` skips that pair and prints a warning to `stderr`.

---

## 4. Running the Experiments

### A. Run a Single Module (`scripts/run_single.sh`)
Use `run_single.sh` to test or debug an individual `(module_id, project, model, target_class)` tuple:
```bash
./scripts/run_single.sh M01 commons.io gemini org.apache.commons.io.ByteOrderMark
```

### B. Run a Full Batch (`scripts/run_all.sh`)
`run_all.sh` regenerates `modules.csv`, deduplicates existing rows for re-run pairs, and executes tasks **strictly sequentially** (required so per-run Chicory cleanup does not terminate sibling processes).

* **Run all modules for a single LLM (recommended first run):**
  ```bash
  ./scripts/run_all.sh --fresh gemini
  ```
* **Add another LLM to the existing `pipeline_summary.csv` (reusing cached $V_1$ EvoSuite tests):**
  ```bash
  ./scripts/run_all.sh claude
  ```
* **Run all models present in `refactored/` from a clean summary table:**
  ```bash
  ./scripts/run_all.sh --fresh
  ```

#### What `--fresh` Does
* **Resets:** Deletes `results/pipeline_summary.csv` before starting so a clean summary table is written from scratch.
* **Preserves:** Keeps cached EvoSuite tests in `evosuite_tests/Mxx/`, compiled classes in `build/`, and per-module directories in `results/<model>/<module_id>/`.

---

## 5. How the 5-Step Pipeline Works (`run_single.sh`)

For every `(module_id, project, model, target_class)` task, `run_single.sh` executes five stages:

1. **Step 1/5 — Dual-JDK Compilation:**
   * Compiles $V_1$ (`rawModules/<project>/<Class>.java`) with **JDK 8** `javac -g` (preserving debug symbols for Daikon).
   * Compiles $V_2$ (`refactored/<model>/<project>/<Class>.java`) with **JDK 17** `javac -g`. If $V_2$ fails to compile, the run logs `COMPILE_FAIL` with `verdict = 2` and exits cleanly.
2. **Step 2/5 & 2b/5 — Search-Based Test Generation (JDK 8) & Compilation (JDK 17):**
   * If `evosuite_tests/<module_id>/` does not yet exist, runs **EvoSuite 1.2.0** on $V_1$ (`-Dsearch_budget=120`, `-seed=42`) to maximize branch coverage without ever seeing $V_2$ or developer tests.
   * Rewrites `separateClassLoader = false` and `mockJVMNonDeterminism = false` in `*_ESTest.java` so Daikon's `ChicoryPremain` agent can instrument classes on JDK 17 without ByteBuddy classloader conflicts.
   * Subsequent models (`claude`, `chatGPT`, etc.) automatically reuse the exact same $V_1$ test suite for an apples-to-apples differential comparison.
3. **Step 3a–3c/5 — Baseline Verification & Daikon Chicory Tracing (JDK 17):**
   * **Step 3a (Baseline Sanitization):** Runs the generated tests against $V_1$ under JDK 17 (`-Xmx4g` plus required `--add-opens` flags). Any test method that fails on $V_1$ itself due to JDK 8 → 17 internal behavior differences (e.g., `CharsetEncoder` exception wrapping) is automatically annotated with `@org.junit.Ignore` so $V_2$ is only judged against behaviors that hold on $V_1$.
   * **Step 3b & 3c (Trace Capture):** Executes the sanitized test suite on $V_1$ and $V_2$ under `daikon.Chicory` (`STEP_TIMEOUT` per stage), recording compressed execution traces (`v1.dtrace.gz` and `v2.dtrace.gz`). The target classes come **before** `daikon.jar` on the classpath: `daikon.jar` bundles its own copies of commons-io/commons-lang3, including the target classes, and would otherwise be traced instead of $V_1$/$V_2$.
4. **Step 4a–4b/5 — Invariant Inference & Differential Checking:**
   * **Step 4a:** Runs `daikon.Daikon` on `v1.dtrace.gz` to infer likely program invariants (`v1.inv.gz`) across `:::ENTER`, `:::EXIT`, and `:::OBJECT` program points. Heap is `DAIKON_XMX` (default `4g`); a run that exits non-zero or writes no `v1.inv.gz` is a pipeline error.
   * **Step 4b:** Runs `daikon.tools.InvariantChecker --conf --verbose` to check whether $V_2$'s execution trace (`v2.dtrace.gz`) violates any $V_1$ invariants.
5. **Step 5/5 — Verdict Calculation & Logging:**
   * `scripts/compare_junit.py` compares the two Chicory JUnit runs (`junit_v1.log` vs `junit_v2.log`): only tests that fail on $V_2$ **and pass on $V_1$ in the same kind of run** count. Each is classed as:
     * `api`: observable through $V_1$'s public/protected API. Counts toward the verdict.
     * `internal`: the generated test reached something a refactoring may legitimately change. That is private/package-private members (`IllegalAccessError`, or a linkage error on a member that `javap` shows is not public/protected in $V_1$), or the exact frame an exception is thrown from (EvoSuite's "Exception was not thrown in X but in Y"). Reported, not counted.

     Per-test classes are written to `junit_diff.csv`.
   * Counts semantic invariant violations (`inv_check.log`) and appends one summary row to `results/pipeline_summary.csv`.

---

## 6. Interpreting Results & Artifacts

### Master Summary Table (`results/pipeline_summary.csv`)
View the formatted table in the terminal at any time:
```bash
column -t -s',' results/pipeline_summary.csv
```

| Column | Description |
| :--- | :--- |
| `module_id` | Deterministic module identifier (`M01`–`M12`) |
| `project` | Source benchmark module (`commons.io` or `commons.lang3`) |
| `model` | LLM identifier matching `refactored/<model>/` (`chatGPT`, `claude`, `deepseek`, `gemini`) |
| `target_class` | Fully qualified Java class name |
| `branch_coverage` | Branch coverage (`0.0`–`1.0`) achieved by EvoSuite on $V_1$ |
| `junit_v2_failures` | Tests that fail on $V_2$, pass on $V_1$ (both under Chicory), and are observable through the public/protected API (or `COMPILE_FAIL` / `PIPELINE_ERROR`) |
| `junit_v2_internal` | Tests that fail on $V_2$ only because they reach $V_1$ internals or check the exact throw site. Reported, not counted in `verdict` |
| `falsified_invariants` | Count of semantic $V_1$ invariants violated by $V_2$'s execution trace |
| `verdict` | **`0`** = Behaviorally Equivalent (`Clean`); **`1`** = Behavioral Regression (`Flagged`); **`2`** = Build/Execution Error (`COMPILE_FAIL` / `PIPELINE_ERROR` — not a behavioral finding, exclude from FNR/FPR) |
| `runtime_sec` | Total wall-clock runtime in seconds |

### Why JVM Memory-Address Invariants Are Filtered
In `inv_check.log`, Daikon's `OneOfScalar` prints `"<var> has only one value"` exclusively for `HASHCODE` object pointers (JVM memory addresses such as `UTF_8=887596583` vs. `UTF_8=1340508085`). Because $V_1$ and $V_2$ execute in separate JVM processes, object identity addresses naturally differ even when object state, array contents, and return values are identical. `run_single.sh` preserves the full raw output in `inv_check.log` for inspection. Two kinds of violation are left out of `falsified_invariants`:
* Any invariant containing `has only one value`. This includes the array form `... has only one value, of length 1`, which covers object arrays such as observer lists.
* Violations at line-numbered exit points (`:::EXIT246`). Daikon names these by source line. After a refactoring, the same number points to a different return statement, so they can't be compared across versions. Each method's combined `:::EXIT` point is still checked.

Known remaining artifact: a class whose `hashCode()` uses `getClass().hashCode()` (e.g. `ByteOrderMark`) yields a different `return` value in each JVM.

### Per-Module Inspection Files (`results/<model>/<module_id>/`)
When a module receives `verdict = 1`, inspect these files to diagnose the root cause:
* `compile_v2.log` — Compiler diagnostics if `junit_v2_failures` is `COMPILE_FAIL`.
* `junit_v2.log` — Exact failing JUnit test names, stack traces, and assertion diffs on $V_2$.
* `junit_diff.csv` — Each $V_2$ failure classed as `api`, `internal`, or `also_fails_on_v1`.
* `inv_check.log` — Exact program points (`:::ENTER`, `:::EXIT`, `:::OBJECT`) and sample values where $V_2$ violated $V_1$'s inferred invariants.
* `v1.inv.gz` — Full serialized Daikon invariant model (printable via `java -cp lib/daikon-5.9.0/daikon.jar daikon.PrintInvariants results/<model>/<module_id>/v1.inv.gz`).

---

## 7. Troubleshooting

* **`ERROR: V1 failed to compile` (`cannot find symbol`):**
  Verify that `lib/` contains `commons-io-2.23.0-20261206.140940-238.jar` and `commons-lang3-3.22.0.jar` and no older `commons-*.jar` versions.
* **Chicory or Daikon timeout (`PIPELINE_ERROR`):**
  Increase `STEP_TIMEOUT` in `scripts/run_single.sh` for classes with large state spaces or many generated tests. If the error says the step "was killed", it was likely out of memory: re-run with a larger heap, e.g. `DAIKON_XMX=6g ./scripts/run_single.sh M03 commons.io deepseek org.apache.commons.io.IOUtils`.
* **Re-generating EvoSuite tests from scratch for one module:**
  Delete `evosuite_tests/<module_id>` and `build/<module_id>/tests`, then re-run `./scripts/run_single.sh ...`.
* **Windows CRLF (`\r`) errors in Bash:**
  Re-run `sed -i 's/\r$//' scripts/*.sh scripts/*.py` **inside a WSL/Linux shell**. Do not pass it through `wsl.exe -- bash -lc "..."` from PowerShell or Git Bash: the `\r` loses its backslash on the way, and sed then deletes a trailing letter `r` from every line.

---

## 8. Ground Truth: Upstream-Test Oracle (`scripts/run_ground_truth.sh`)

The pipeline is scored against an oracle it never sees. `oracle_private/` holds the real upstream JUnit 5 test file for each of the 12 classes, fetched from the commits that match `rawModules/` exactly (`oracle_private/PROVENANCE.md` lists the commits and files).

```bash
./scripts/run_ground_truth.sh
```

* Compiles each test file against $V_1$ and against every $V_2$, then runs it with the JUnit console launcher in `lib/oracle/` (JDK 17, 90 s per run).
* Writes `oracle_private/ground_truth.csv`, one row per variant (`v1`, `v2_<model>`): `compiles`, `tests_found`, `tests_passed`, `tests_failed`, `verdict`, `notes`. Full logs are in `oracle_private/build/<module_id>/<variant>_run.log` (`_compile.log` for compile errors).
* `verdict` in that file is absolute (any failing test). Some $V_1$s already fail tests (M04, M05, M08: missing resource files), so a regression is judged **relative to $V_1$**: a test that passes on $V_1$ and fails on $V_2$. `analysis/oracle_vs_pipeline.py` does this (section 10).
* Known gaps: M03's `IOUtilsTest` does not compile against $V_1$, so M03 has no oracle; M12 claude's $V_2$ does not compile.
* `oracle_private/ground_truth_prefix_header_bug.csv` is the file as first written, when its header had one column too many. The fixed file holds the same counts, re-read from the run logs.

The upstream suites are a partial oracle. For the 12 review-panel pairs they were complemented by a hand audit and small witness programs (section 10).

---

## 9. Manual-Review Baseline (`human_review/`)

See `human_review/README.md` for the full layout and instrument revision log.

1. `python3 scripts/sample_panel.py` draws the 12-pair panel (seed `20261210`, 3 pairs per model, one per class) and builds the reviewer packet in `human_review/packet/` (`P01`–`P12` with `V1_legacy/`, `V2_refactored/`, `changes.diff`, plus `INSTRUCTIONS.md`, `review_form_template.csv`, `review_orders.csv`). The pair-to-model key is in `human_review/panel/UNBLINDING_KEY.csv` and is not given to reviewers.
2. Each reviewer fills one copy of `review_form_template.csv` in their own order from `review_orders.csv`.
3. Returned forms go in `human_review/responses/` as `R<n>.csv`. Only reviewers who completed all 12 pairs are analysed (`PROTOCOL_CHANGES.md`, D5).

---

## 10. Analysis (`analysis/`)

Run from the project root, after sections 4, 8 and 9:

| Step | Command | Output |
| :--- | :--- | :--- |
| Witnesses for regressions the upstream tests miss | `./analysis/witnesses/run_witnesses.sh` (WSL) | `analysis/witnesses/witness_results.txt` |
| Bucket every EvoSuite failure on $V_2$ by cause | `python3 analysis/bucket_pipeline_failures.py` | `analysis/pipeline_failure_buckets.csv` |
| Full 48-pair pool: oracle vs pipeline, figures | `python analysis/oracle_vs_pipeline.py` | `analysis/stats/POOL48.md`, `pool48_per_pair.csv`, `pool48_by_model.csv`, `analysis/figures/fig_*.png/.pdf` |
| Panel statistics: reviewers vs pipeline | `python -I analysis/compute_stats.py` | `analysis/stats/STATS.md`, `detector_metrics.csv`, `mcnemar.csv`, `per_pair.csv` |

Hand-made inputs, kept as files so every number can be traced:

* `analysis/regression_coding.csv` and `REGRESSION_CODING.md`: ground truth for each panel pair (evidence level, category) and the audited pipeline outcome. Coding frame in `REGRESSION_CODING.md`.
* `analysis/audits/`: per-pair audits (`Pxx.md`) and the audit of every pipeline flag and error (`PIPELINE_FLAGS_POSTFIX.md`).
* `analysis/pool48_attribution.csv`: for each oracle-confirmed problem in the full pool, whether the pipeline's flag was actually caused by it.

`oracle_vs_pipeline.py` needs matplotlib for the figures (`pip install matplotlib`); without it, it writes the tables only. All other analysis scripts use the Python standard library.