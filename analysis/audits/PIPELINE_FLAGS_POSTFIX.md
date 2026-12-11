# Audit of the post-fix pipeline flags (all 48 pairs)

Audited against the re-run in `results/pipeline_summary.csv` (log: `results_rerun_2026-12-11.log`). The pre-fix results are kept in `results_prefix_2026-12-11/`.

Batch totals: 48 runs, 27 verdict 0, 14 verdict 1, 7 verdict 2.

`run_all.sh` prints "Verdict 1 (Flag): 15" because it counts M12 claude's `COMPILE_FAIL` row (verdict 2, exit 0) as flagged. Its counter needs to read verdict 2 as an error.

## Every verdict-1 row

| Rows | Signal | Cause | Real? |
|---|---|---|---|
| M07 deepseek | 2 V2-only test failures (`test26`, `test56`) | `formatPeriod` with an optional `[...]` block throws `StringIndexOutOfBoundsException` in `OptionalBlockTracker.checkOptionalPrefix` (V2 line 603). The upstream suite fails 8 optional-block tests with the same exception (`oracle_private/build/M07/v2_deepseek_run.log`). | **Yes — true positive** |
| M01 × 4 models | 1 invariant: `hashCode():::EXIT return == <const>` | V1's `hashCode()` starts from `getClass().hashCode()`, an identity hash that differs in every JVM. All four models get the identical count. | Artifact (JVM identity) |
| M05 × 4 models | 46 invariants, all on `thresholdConsumer.getClass().getName() == ...IOConsumer$$Lambda$228/0x...` | Runtime-generated lambda class names differ between JVMs. All four models get the identical count. | Artifact (JVM identity) |
| M11 chatGPT | 8 invariants: `max/min(a,b,c):::EXIT a == return` | V1 reassigns parameter `a` (`if (b > a) a = b; ... return a;`); V2 returns `Math.max(Math.max(a, b), c)`. Daikon reads `a` at EXIT as the parameter's final value, so "`a == return`" was only ever true because V1 overwrote `a`. Returned values are the same. | Artifact (parameter reassignment) |
| M10 gemini | 4 invariants on `getFraction(int,int)` / `getReducedFraction(int,int)` EXIT: `numerator == return.numerator` etc. | Same mechanism: V1 normalizes and reduces by reassigning `numerator`/`denominator`; V2 uses `final` parameters and computes into new values. | Artifact (parameter reassignment) |
| M02 gemini | 2 invariants: `read(byte[],int,int):::EXIT off >= return`, `skipBytes(long):::EXIT n one of {...}` | V1 advances `off += chunk; len -= chunk;` and `n -= chunk`; V2 declares them `final`. | Artifact (parameter reassignment) |
| M10 deepseek | 3 invariants on `Fraction(int,int):::EXIT` (e.g. `this.denominator >= 1` "invalidated by" 0) | DeepSeek removed the `toString`/`toProperString` cache fields and added a `MAX_DENOMINATOR` constant. The traced record (`ZERO = new Fraction(0, 1)`) actually has `denominator = 1` and `hashCode = 992`. InvariantChecker reads V2 records against V1's variable declarations, so values land in the wrong slots. | Artifact (field-set mismatch) |
| M03 deepseek | 3 V2-only test failures (`test199`, `test221`, `test225`) | `test199` and `test225` call `IOUtils.resourceToByteArray("")`, which lists the class-output folder; V2's folder also holds DeepSeek's new `AbstractScratch*` classes (`analysis/audits/P10.md`). `test221` fails the same way, its expected size doubled (136 → 270); this is inferred, not traced. None of the three touches the real scratch-buffer regression. | Artifact (build folder); real regression not detected |

## Every verdict-2 row

- **M03 chatGPT, claude, gemini:** Daikon inference hit the 360-second `STEP_TIMEOUT` without writing `v1.inv.gz`. (Before the fix it died; it now runs on the real `IOUtils`, which yields a larger trace.)
- **M12 chatGPT, deepseek, gemini:** V1's Chicory trace ends in a half-written record. `test116` times out under tracing, and Daikon rejects the whole file. `daikon.FileIO.continue_after_file_exception=true` does not help.
- **M12 claude:** V2 does not compile.

## Verdict-0 rows of note

- **M04 deepseek (panel P03), a real regression:** no failure and no invariant. The generated tests never read a zero byte through an observer.
- **M07 claude:** 10 V2-only failures, all classed `internal` and not counted.

## Pipeline against ground truth

The ground truth is the upstream oracle plus the panel audits.

| | Real regressions | Caught for the right reason | Flags on clean pairs |
|---|---|---|---|
| Panel (12 pairs; 1 error) | 3 (P03, P05, P10) | 0 | 3 of 8 non-error clean pairs (P01, P07, P09) |
| All 48 pairs, upstream-oracle regressions only | M04 deepseek, M07 deepseek | 1 (M07 deepseek) | — (most of the 48 have no audit beyond the oracle) |

**12 of the 13 artifact flags are invariant flags, and each falls into one of four mechanical classes.** The 13th, M03 deepseek, is test-based: its tests list the build folder.
- Two are JVM-identity values: identity hash codes and lambda class names.
- Two come from the trace format: parameters reassigned in V1, and changed field sets.

All four can be detected without knowing the code's intent, so they are candidates for further filters:
- **Hashes and lambda names:** drop invariants comparing `getClass().getName()` of lambda classes or a constant `hashCode` return.
- **Parameter reassignment:** drop EXIT invariants on a non-`orig()` parameter where V1 reassigns that parameter.
- **Field-set changes:** compare only program points whose declarations match between V1 and V2.

Each filter must be checked to suppress nothing real before it is adopted.
