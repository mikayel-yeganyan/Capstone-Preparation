# Oracle Provenance

This folder holds the **real upstream developer JUnit test suites** for the 12 target
classes, used only as the offline ground-truth oracle. It is intentionally kept out of
`rawModules/` and `refactored/` (the blinded workspace seen by the pipeline and by human
reviewers) and out of EvoSuite's/the LLMs' view.

## Pinned source commits

`rawModules/*.java` are not a curated "legacy" dataset — they are an untagged
`git clone` of each repo's default branch, taken a few weeks before this assignment
(see `scripts/generate_modules.py` / `SWE-Refactor/SWE-Refactor/code/clone.sh`, which
clones `master` with no `--branch`/commit pin). Diffing every rawModules file against
each repo's commit history pinned the exact snapshot:

| Repo | Pinned commit |
| --- | --- |
| `apache/commons-io` | [`2692e2477a`](https://github.com/apache/commons-io/commit/2692e2477a) |
| `apache/commons-lang` (commons-lang3) | [`69a001132d`](https://github.com/apache/commons-lang/commit/69a001132d) |

All 12 test files below were fetched from these exact commits (not current HEAD, which
has since diverged) so the oracle matches the exact `V1` behavior in `rawModules/`.

## Fetched files

| Target class (`rawModules/`) | Oracle test file | `@Test` count |
| --- | --- | --- |
| `commons.io/ByteOrderMark.java` | `commons.io/ByteOrderMarkTest.java` | 10 |
| `commons.io/CharSequenceInputStream.java` | `commons.io/CharSequenceInputStreamTest.java` | 38 |
| `commons.io/IOUtils.java` | `commons.io/IOUtilsTest.java` | 135 |
| `commons.io/ObservableInputStream.java` | `commons.io/ObservableInputStreamTest.java` | 17 |
| `commons.io/ThresholdingOutputStream.java` | `commons.io/ThresholdingOutputStreamTest.java` | 11 |
| `commons.io/WindowsLineEndingInputStream.java` | `commons.io/WindowsLineEndingInputStreamTest.java` | 21 |
| `commons.lang3/DurationFormatUtils.java` | `commons.lang3/DurationFormatUtilsTest.java` | 49 |
| `commons.lang3/EqualsBuilder.java` | `commons.lang3/EqualsBuilderTest.java` | 61 |
| `commons.lang3/FastDateParser.java` | `commons.lang3/FastDateParserTest.java` | 21 |
| `commons.lang3/Fraction.java` | `commons.lang3/FractionTest.java` | 22 |
| `commons.lang3/NumberUtils.java` | `commons.lang3/NumberUtilsTest.java` | 129 |
| `commons.lang3/StrBuilder.java` | `commons.lang3/StrBuilderTest.java` | 92 |

Fetched via `raw.githubusercontent.com/<repo>/<pinned-commit>/<path>`.

## Caveats

- These are the real commons-io/commons-lang3 test suites, not synthetic ground truth —
  but because `rawModules/` is current (not legacy) code, they test modern behavior, not
  a historical legacy baseline. The "legacy Java 8 → Java 17" framing from Assignment 8
  does not actually describe this corpus; see the deviation log for how this is reported.
- Not yet verified to compile/pass against `rawModules/` as-is (next step).
- `IOUtilsTest.java` and `NumberUtilsTest.java` are large (135 and 129 tests) and may
  exercise methods outside the specific target class surface touched by the LLM
  refactorings — worth scoping down if runtime becomes a problem.
