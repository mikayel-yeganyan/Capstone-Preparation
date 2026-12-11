# Regression Coding — Preliminary Panel (Sub-RQ1)

Scope: the 12 pre-registered panel pairs (`human_review/panel/UNBLINDING_KEY.csv`). Every pair flagged by any source (reviewer, pipeline, upstream oracle) was adjudicated; confirmed regressions were then coded. Per-pair data: [`regression_coding.csv`](regression_coding.csv).

> **Pipeline columns are from the fixed pipeline (re-run).** The first run had two bugs: `daikon.jar` shadowed the target classes on the classpath, and V2 test failures were never compared against V1 failures from the same kind of run. Its results are invalid and are kept only in `results_prefix_2026-12-11/`. Each post-fix flag is audited in [`audits/PIPELINE_FLAGS_POSTFIX.md`](audits/PIPELINE_FLAGS_POSTFIX.md).

## Codebook

The operational codes are the review form's categories (instrument v2), each mapped to the Assignment 8 labels (Richter et al., 2022; Wu et al., 2026):

| Code | Meaning | Assignment 8 label |
|---|---|---|
| `STATE` | Object/field/observer state ends up different | state-mutation failure |
| `BOUNDARY` | Off-by-one, `<` vs `<=`, range/index limit | unhandled edge case |
| `NULL_EDGE` | Null, empty, zero or other edge value handled differently | unhandled edge case |
| `LOGIC` | Condition, branch, type check or loop logic changed | functionality-twisting |
| `EXCEPTION` | Exception type, message or timing changed | functionality-twisting |
| `RESOURCE` | Streams, buffers, thread-locals opened/closed/reused differently | — (emergent; added in instrument v2) |
| `OTHER` | Anything else | — |

Assignment 8's "variable misuse" label had no instance.

Other fields coded per pair:

- **Evidence level:**
  - `E1`: upstream oracle test outcome.
  - `E2`: an execution witness (a minimal program that runs on V1 and V2 and shows the difference).
  - `A`: an audit of the pipeline's failures (`analysis/audits/`).
  - `E3` (audit-only, no execution) would be weakest; no regression rests on it.
- **Refactoring move:** what the LLM was trying to do when it introduced the change.
- **LLM self-report:** what the model's own change summary (`refactored/<model>/<project>/Meta/*.txt`, hidden from reviewers) said about behavior.
- **Reviewer scoring:**
  - `TP`: flagged, and the suspected line range contains the defect.
  - `FP`: flagged a pair with no regression.
  - `FN`: missed a regression.
  - `TN`: correctly passed a clean pair.

## Ground truth

**3 of 12 panel pairs (25%) contain a behavioral regression.**

| Pair | Class (model) | Code | Evidence | What changed |
|---|---|---|---|---|
| P03 | `ObservableInputStream` (DeepSeek) | `NULL_EDGE` (+`STATE`) | E1 | `read()` no longer notifies observers of a byte whose value is 0. The merged `notifyRead` helper reuses the bulk-read guard `result > 0` (a count) for the single-byte result (a value). Upstream tests `testDataByteCalled_ctor/_add` fail on V2 only. |
| P05 | `ByteOrderMark` (DeepSeek) | `LOGIC` | E2 | `equals()` changed from `instanceof` to `getClass()`. The class is public and non-final with a public constructor, so a subclass with identical bytes was equal to `UTF_8` on V1 (both directions) and is not on V2. The upstream suite does not cover subclasses. |
| P10 | `IOUtils` (DeepSeek) | `RESOURCE` (+`STATE`) | E2 | `skip()`'s new supplier acquires the thread-local scratch buffer inside try-with-resources, which releases and zeroes it before `skip` reads into it. A nested `ScratchBytes.get()` during `read()` now receives the very array being read into (V1: a fresh array). The upstream test file did not compile (missing helper), so only the witness covers this. |

The other 9 pairs show no regression. Seven of them are backed by the upstream suite plus an audit showing every pipeline failure is an artifact. P01 and P12 are backed by the upstream suite only; their pipeline failures fall entirely in the artifact buckets and were not hand-audited. P06's ~1,000-line diff was not fully hand-audited.

### Cross-cutting observations (exploratory, n = 3)

- **All three regressions come from DeepSeek**, which is all three of DeepSeek's panel pairs. None came from ChatGPT, Claude or Gemini (0/9). With 3 pairs per model this cannot separate a model effect from a module effect: all three are commons-io classes with stateful I/O semantics.
- **None is a syntax-modernization error.** Each came from an unrequested "improvement":
  - P03: a deduplication that merged two paths with different semantics.
  - P05: a contract "fix" aligning `equals` with `hashCode`.
  - P10: an allocation "optimization".
- **The model asserted behavior preservation each time.** The DeepSeek change summaries mark all three changes as equivalent. P05's acknowledges the subclass difference but dismisses it ("only subclasses (none exist) differ"). P10's states "identical bytes skipped" and does not mention the release of the scratch buffer.
- **The upstream oracle caught only 1 of 3.** P05 and P10 needed execution witnesses. This supports keeping the dual-oracle design (tests + manual audit with witnesses) rather than treating the developer suite as complete ground truth.

## Reviewer scoring

| | TP | FN | FP | TN | FNR | FPR | Location correct on TPs |
|---|---|---|---|---|---|---|---|
| R1 | 3 | 0 | 1 (P08) | 8 | 0/3 | 1/9 | 3/3 |
| R2 | 2 | 1 (P10) | 0 | 9 | 1/3 | 0/9 | 2/2 |

- **R1's false positive (P08):** a pattern-matching `instanceof` dispatch in `EqualsBuilder` that is equivalent, because the preceding `getClass()` check already guarantees both arrays share a class.
- **R2's miss (P10):** the scratch-buffer release. R2 noticed the contradiction between comment and code but did not flag it ("didn't want to flag just a comment").

Both reviewers reported only skimming P06 (`diff_read` did not exist in v1). With n = 3 regressions, these rates are illustrations of the scoring, not estimates.

## Pipeline (fixed, re-run)

On the panel, the pipeline flagged 5 pairs, passed 6 and errored on 1 (P04, a truncated trace).

**Regressions (3): none caught for the right reason.**
- **P03:** missed. No generated test reads a zero byte through an observer.
- **P05:** flagged only by an identity-hash `hashCode()` artifact, which all four models share.
- **P10:** flagged only by tests that list the build folder, which holds DeepSeek's new helper classes. The scratch-buffer bug is never exercised.

**Clean pairs: 3 false positives out of 8 (P01, P07, P09).** All three come from invariants, not tests:
- P07: lambda class names that differ between JVMs.
- P01 and P09: V1 reassigns parameters, so Daikon sees V1's final parameter values as part of the method's contract.

Across all 48 pairs there is **one true positive for the right reason**: M07 DeepSeek (`DurationFormatUtils`), outside the panel. Its optional `[...]` blocks throw `StringIndexOutOfBoundsException`, and 8 upstream tests fail the same way.

Of the 13 artifact flags, 12 are invariant flags in four mechanical classes: two are JVM identity values (hash codes, lambda names), and two come from the trace format (parameter reassignment, changed field sets). The 13th (M03 deepseek) is a test-based artifact from listing the build folder. The four invariant classes are candidates for further filtering.

Exploratory reading, n = 3: once its bugs are fixed, the test-failure check no longer raises false alarms, but generated tests rarely reach the changed behaviour. The upstream suite caught P03 and M07; the pipeline caught M07 only.

## Reproduce

- Ground truth: `scripts/run_ground_truth.sh` → `oracle_private/ground_truth.csv` and `oracle_private/build/<module>/<variant>_run.log`.
- Witnesses (P05, P10): `bash analysis/witnesses/run_witnesses.sh` in WSL → `analysis/witnesses/witness_results.txt`.
- Pipeline (fixed): `./scripts/run_all.sh --fresh` → `results/pipeline_summary.csv`, with per-test classes in `results/<model>/<module>/junit_diff.csv`.
- Pre-fix failure buckets (historical; they read the pre-fix logs, so point the script at `results_prefix_2026-12-11/`): `python3 -I analysis/bucket_pipeline_failures.py` → `analysis/pipeline_failure_buckets.csv`.
- Per-pair audits: `analysis/audits/P02.md`, `P04.md`, `P06.md`, `P07.md`, `P09.md`, `P10.md`, `P11.md`.
