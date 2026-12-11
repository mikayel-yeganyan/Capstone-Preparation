# Protocol Changes: Deviations from Assignment 8

**Deliverable 1.2 of Assignment 9.** This file catalogues the meaningful differences between the protocol in *Capstone Preparation_Assignment 8.pdf* and the preliminary study actually carried out. Each entry records:
- why the deviation occurred;
- when it was decided relative to observing results;
- how it affects interpretation and validity.

**When decided** uses three values:
- **Before results:** decided before any pipeline, oracle or review outcome was seen.
- **After results:** decided after seeing some outcomes. These are post-hoc and must be read as such.
- **Constraint:** forced by data, tooling or time rather than chosen.

---

## 1. Summary

| ID | Area | Assignment 8 planned | Actually done | When decided |
|---|---|---|---|---|
| D1 | Corpus | Legacy Java ≤ 8 code | Current library code | Constraint |
| D2 | Corpus size | 30 classes from Apache Commons, Spring, Guava | 12 classes, all Apache Commons (6 commons-io, 6 commons-lang3) | Constraint |
| D3 | LLMs | 3 models (GPT-4o, DeepSeek-Coder-V2, Claude 3.5 Sonnet) with recorded temperature/seeds | 4 models; versions recorded where the service reports them; no temperatures or seeds | Before results |
| D4 | Workload and panel | 90 refactorings; panel of 30 (10/model) chosen to mix clean and faulty pairs | 48 refactorings; pipeline on all 48; panel of 12 (3/model) drawn at random with a fixed seed | Before results |
| D5 | Reviewers | 5 professional engineers, each reviewing all pairs | 4 reviewers recruited; 2 completed all 12 pairs and are analysed | Constraint |
| D6 | Ground truth | Run existing unit tests on both versions | Dual oracle: upstream suites at pinned commits, plus manual audit and execution witnesses on the panel | Mixed (see entry) |
| D7 | Treatment design | EvoSuite + Daikon + "trace alignment configurations" (Yuan et al., 2026) | EvoSuite + Daikon invariant checking + differential JUnit; no trace alignment | Before results |
| D8 | Pipeline fixes | — | Two defects found and fixed after the first results; failure classification and invariant filters added | After results |
| D9 | Pipeline scoring | Flagged / not flagged | Three verdicts (clean, flagged, error); flags scored by verdict and by attribution | After results |
| D10 | Metrics | FNR, review time, CC and Halstead complexity, regression categories | FNR kept; FPR, localisation, confidence, `diff_read`, runtime and LLM self-report added; complexity metrics not collected | Mixed |
| D11 | Sub-RQ1 coding | Richter et al. (2022) labels | 7-code operational codebook mapped to Assignment 8 labels; `RESOURCE` emerged | Before the reviews; codes applied after |
| D12 | Sub-RQ2 | Complexity × method interaction (Friedman / RM-ANOVA) | Not addressed | Constraint |
| D13 | Sub-RQ3 | Which invariant categories catch regressions humans miss | Not answerable: no invariant flagged a real regression after the fix | After results |
| D14 | Statistics | Paired McNemar; Friedman / RM-ANOVA; effect sizes and CIs | Exact McNemar on per-pair correctness, exact Clopper-Pearson CIs, Cohen's kappa; no Friedman/ANOVA | After pipeline results, before reviewer data was analysed |
| D15 | Ethics and consent | Not specified | No formal ethics review and no written consent. Reviewers were asked informally and knew the purpose and how their data would be used. Responses are anonymised (R1, R2) | Constraint |
| D16 | Use of generative AI | Not specified | LLMs wrote all V2 code from one prompt with no human edits. An LLM assistant (Claude, via Claude Code) helped with the audits, improving and correcting the scripts, and editing the paper | Constraint |

---

## 2. Dataset and experimental units

### D1. The corpus is current library code, not legacy code
- **Assignment 8:** "Written originally in Java 8 or earlier"; the study is framed as Java 8 → 17 modernization of legacy code.
- **Actual:** the files in `rawModules/` are taken from each repository's default branch. [oracle_private/PROVENANCE.md](oracle_private/PROVENANCE.md) pins them to commons-io `2692e2477a` and commons-lang `69a001132d`. This is maintained, current code. It still compiles under JDK 8, which the pipeline relies on.
- **Why:** arranging runtime environments for genuinely legacy releases proved difficult: old JDKs, build tooling and dependency versions. Current versions were used instead.
- **When:** constraint.
- **Effect:** the study cannot claim to measure *legacy* modernization. The paper must describe it as LLM refactoring of mature Java library code. Well-maintained code may be easier to refactor safely than real legacy code, so regression rates may be underestimated relative to the target population in Assignment 8.

### D2. 12 classes from two Apache Commons libraries instead of 30 from three ecosystems
- **Assignment 8:** 30 classes from mature repositories such as Apache Commons, Spring and Guava.
- **Actual:** 12 classes (M01–M12): six from commons-io, six from commons-lang3 ([modules.csv](modules.csv)).
- **Why:** time constraints. Preparing, refactoring, running and auditing 30 classes across three ecosystems was not feasible in the time available, so the existing refactored files were used.
- **When:** constraint.
- **Effect:**
  - Lower statistical power.
  - Results cannot be generalised beyond two utility libraries in one ecosystem.
  - There is no framework code like Spring and no collection-heavy code like Guava.

### D3. Four LLMs, with incomplete version and sampling records
- **Assignment 8:** three models (OpenAI GPT-4o/GPT-4-Turbo, DeepSeek-Coder-V2-Instruct, Claude 3.5 Sonnet). Assignment 8 promised "exact LLM prompts and temperature seeds".
- **Actual:** four model families: `chatGPT`, `claude`, `deepseek` and `gemini`.
  - Model versions were recorded only for the services that report which model is currently in use:
    - [refactored/claude/model.txt](refactored/claude/model.txt): "Claude Sonet 5.5", thinking level medium.
    - [refactored/gemini/model.txt](refactored/gemini/model.txt): "Gemini 4 Hydrogen", thinking level medium.
  - The ChatGPT and DeepSeek interfaces did not report the model version, so none is recorded for them.
  - No temperature or seed was recorded for any model.
- **Why:** the refactorings were produced through the services' own interfaces, which expose the model version only in some cases and do not expose sampling settings.
- **When:** before results.
- **Effect:**
  - The V2 files cannot be regenerated exactly. Everything downstream of them is reproducible, because they are kept as fixed artifacts.
  - "Model" is only loosely defined for two of the four, so per-model observations are weaker.
  - Adding Gemini is a design change, not merely a substitution.

### D4. 48 refactorings; pipeline run on all; human panel of 12 drawn at random
- **Assignment 8:** 90 refactorings, then a balanced panel of 30 (10 per model) "exhibiting a mix of clean refactorings and subtle functionality-twisting errors".
- **Actual:**
  - 12 classes × 4 models = 48 V1/V2 pairs. The pipeline and the upstream oracle ran on all 48.
  - The human panel is 12 pairs, one variant per class and 3 per model. They were drawn by [scripts/sample_panel.py](scripts/sample_panel.py) with seed `20261210`.
  - The draw happened before any review data existed and without looking at pipeline or oracle results. The SHA-256 of the unblinding key is recorded in [human_review/README.md](human_review/README.md).
- **Why:**
  - The selection rule in Assignment 8 needs ground truth before choosing the panel, which would allow the error mix to be shaped.
  - A seeded random draw avoids that.
  - 12 pairs is a feasible review load of 2–4 hours per reviewer.
- **When:** before results.
- **Effect:**
  - The random draw is unbiased but produced only 3 regressions out of 12, all from DeepSeek. Sensitivity estimates therefore have very wide intervals (D14).
  - With 3 pairs per model, model and module effects cannot be separated.

### D5. Fewer reviewers than planned
- **Assignment 8:** 5 professional software engineers (≥ 3 years of enterprise Java and code-review experience), each reviewing every pair.
- **Actual:**
  - 4 reviewers were recruited, through personal contact (a friend and a colleague of the researcher among them).
  - 2 of them could not allocate enough time to review all 12 pairs. Only the 2 complete reviews are included in the analysis; partial reviews are excluded.
  - The 2 analysed reviewers (R1, R2) are junior-to-mid Java developers with about 2-3 years of experience each, below the 3-year minimum in Assignment 8. They stay anonymous.
- **Why:** recruitment within a short period, and time constraints for the participants.
- **When:** constraint. The rule to analyse only complete reviews was set before the review data was analysed.
- **Effect:**
  - Reviewers are below the planned experience level, so human FNR may be overestimated relative to the target population. Personal acquaintance with the researcher may also change motivation or care.
  - Two reviewers is well below the five planned, so reviewer-level variation cannot be estimated and the human FNR/FPR rest on two people.
  - The two reviewers who finished may differ systematically from those who did not (for example, in available time or motivation).
  - Every analysis that pools or compares reviewers (D14) has correspondingly low power.

---

## 3. Ground truth

### D6. A dual oracle instead of "existing unit tests"
- **Assignment 8:** "Execute existing unit tests on both versions to strictly categorize ... translations".
- **Actual:**
  1. **Upstream oracle (all 48 pairs):** the real commons-io and commons-lang3 test files, fetched from the pinned commits, kept out of the pipeline's and reviewers' view in `oracle_private/`, and run on V1 and on every V2 with [scripts/run_ground_truth.sh](scripts/run_ground_truth.sh). Results are in `oracle_private/ground_truth.csv`.
  2. **Manual audit (12 panel pairs):** each pair flagged by any source was audited, giving seven audit reports in [analysis/audits/](analysis/audits/). Suspected regressions were confirmed with small execution witnesses run on V1 and V2 ([analysis/witnesses/](analysis/witnesses/)). The audit and the coding were done by a single coder, with an LLM used to catch mistakes and suggest improvements.

  Evidence levels: E1 = oracle test outcome, E2 = execution witness, A = audit.
- **Why:**
  - Both oracles were chosen because the project's motivation is legacy code that may have no tests, while developer suites remain a strong check.
  - The audits then showed that the upstream suites missed two of the three panel regressions.
- **When:**
  - The dual design was decided before the oracle results.
  - Using witnesses as evidence for P05 and P10 was decided **after** seeing that the oracle did not cover them.
- **Effect:**
  - Better ground truth on the panel: the oracle alone would have scored P05 and P10 as clean.
  - The witnesses were written within this study, which risks confirmation bias. Each one prints a single V1/V2 difference and is re-runnable.
  - The 36 non-panel pairs have oracle-only ground truth, so regressions the oracle misses there are invisible.
  - "Strictly categorize" in Assignment 8's sense is not achievable with tests alone.

---

## 4. Treatment (pipeline)

### D7. What the pipeline does
- **Assignment 8:** EvoSuite for inputs, Daikon for invariants, and "trace alignment configurations (Yuan et al., 2026)".
- **Actual** ([scripts/run_single.sh](scripts/run_single.sh), [README.md](README.md)):
  - Inputs come from **EvoSuite 1.2.0** on JDK 8, run on V1 only, with a 120 s search budget and `-seed=42`. One suite per module is reused unchanged for all four models.
  - On JDK 17, generated tests that fail on V1 itself are automatically `@Ignore`d.
  - **Daikon 5.9.0** (Chicory) traces V1 and V2. Invariants are inferred on V1 and checked against V2's trace.
  - In parallel, the JUnit runs of V1 and V2 are compared.
  - No trace-alignment technique in the sense of Yuan et al. (2026) was implemented.
- **When:** before results (design).
- **Effect:** the treatment should be described as an **EvoSuite + Daikon differential pipeline**, not as trace alignment.

### D8. Pipeline defects found after the first results, and the fixes
- **First run:** all 48 pairs. Its results are kept in the archived pre-fix results folder (`results_prefix_*`). Auditing it showed:
  1. `daikon.jar` bundles its own copies of commons-io and commons-lang3 classes. Because it came first on the Chicory classpath, the pipeline traced and tested **Daikon's copy instead of V1/V2**.
  2. A V2 failure was counted even when V1 failed the same test under the same tracing. The "failure count" was really a 0/1 count of JUnit's summary banner.
- **Fixes:**
  - V1/V2 now come before `daikon.jar` on the classpath.
  - [scripts/compare_junit.py](scripts/compare_junit.py) counts only tests that fail on V2 and pass on V1. It separates failures from tests that reach V1 internals or check exception throw sites (`junit_v2_internal`, reported but not counted).
  - Daikon failures are now reported as errors, and the heap size is configurable.
  - Two invariant filters were added:
    - object-identity artifacts (`has only one value`, including the array form);
    - line-numbered exit points (`:::EXIT<line>`), whose numbers shift when a refactoring moves code.
- The pipeline was then re-run on all 48 pairs (log: `results_rerun_*.log`).
- **When:** **after results.** Every fix and filter was designed after inspecting outputs.
- **Effect:**
  - First-run verdicts are invalid and are not reported as results.
  - The fixes correct defects rather than tune outcomes. They are disclosed because they were made after seeing results.
  - The two filters were tuned on the same data, so they carry a risk of overfitting to this set.

### D9. Pipeline scoring
- Verdict `2` (compile or pipeline error) was added and is excluded from FNR/FPR. Assignment 8 had only flagged vs. not flagged.
- After the post-fix audit ([analysis/audits/PIPELINE_FLAGS_POSTFIX.md](analysis/audits/PIPELINE_FLAGS_POSTFIX.md)), flags are scored two ways:
  - **verdict:** what a tool user sees;
  - **attributed:** a flag on a regression counts only if it was caused by that regression.
- **When:** the error verdict was added before the re-run. Attributed scoring was added after results.
- **Effect:**
  - Verdict scoring overstates the pipeline: on the panel, 2 of 3 regressions were flagged, both for unrelated reasons.
  - Both scores are reported.
  - Four further filters for known false-positive classes were identified but deliberately not applied, to avoid more post-hoc tuning.

---

## 5. Measures and research questions

### D10. Metrics
| Metric | Assignment 8 | Status |
|---|---|---|
| FNR (primary) | Planned | Kept: computed for the pipeline and the reviewers |
| Review time | Planned | Kept: `minutes` per pair |
| Cyclomatic complexity, Halstead | Planned | **Not collected.** Only V1 lines of code and changed lines (`panel_manifest.csv`) |
| Regression categories | Planned | Kept, with a revised codebook (D11) |
| FPR | — | Added: a detector that flags everything has FNR 0 |
| Localisation (suspected range contains the defect line) | — | Added |
| Confidence (1–4), `diff_read` | — | Added in the review form |
| Pipeline runtime | — | Added (excludes EvoSuite generation in the re-run, because the test suites were reused) |
| LLM self-report (Meta notes) | — | Added, exploratory |

**When:** FPR, localisation and confidence were added before results; the LLM self-report after. Complexity metrics were dropped as a constraint.

### D11. Sub-RQ1 coding frame
- **Assignment 8:** Richter et al. (2022) labels: variable misuse, unhandled edge case, state-mutation failure.
- **Actual:** seven operational codes from the review form (`STATE`, `BOUNDARY`, `NULL_EDGE`, `LOGIC`, `EXCEPTION`, `RESOURCE`, `OTHER`), each mapped to an Assignment 8 label ([analysis/REGRESSION_CODING.md](analysis/REGRESSION_CODING.md)). `RESOURCE` has no equivalent in Assignment 8. It was added in instrument v2, after a pilot run of the review instrument showed that no existing code fitted the P10 change.
- **Coding:** done by a single coder, with an LLM used to catch mistakes and suggest improvements. No second human coder and no inter-coder agreement.
- **Effect:**
  - With 3 regressions, frequencies are descriptive only.
  - Single-coder labels are not independently validated.

### D12. Sub-RQ2 (complexity) not addressed
There is no complexity variable (D10) and the N is tiny, so the planned complexity × method analysis (Friedman or repeated-measures ANOVA) was not run. This is a constraint. It is deferred to the thesis.

### D13. Sub-RQ3 (invariant categories) not answerable
After the fix, no falsified invariant on any pair pointed to a real regression. Every invariant flag was a mechanical artifact of one of four kinds: identity hash codes, lambda class names, reassigned parameters, or changed field sets. There are no "effective invariant categories" to rank. The invariant output was instead analysed as a catalogue of false-positive types. Decided after results.

---

## 6. Analysis

### D14. Statistical methods
- **Assignment 8:**
  - A paired McNemar test comparing human and pipeline FNR.
  - Friedman or repeated-measures ANOVA for Sub-RQ2.
  - Effect sizes and confidence intervals "prominently".
- **Actual** ([analysis/compute_stats.py](analysis/compute_stats.py)):
  - **Exact** McNemar tests (binomial on discordant pairs) for each reviewer vs. the pipeline. They compare **per-pair correctness over all non-error pairs**, not FNR alone: with 3 regressions, a regressions-only test has at most 3 discordant pairs and can never reach significance.
  - Exact Clopper-Pearson 95% CIs for sensitivity and FPR.
  - Cohen's kappa and raw agreement between reviewers.
  - For each test, the smallest p-value the test could possibly reach, to make clear when significance is impossible at this N.
  - No Friedman/ANOVA (D12).
  - No standardised effect size: discordant counts contain zeros, so odds ratios are undefined. Raw proportions and their intervals are reported instead.
- **When:** after the pipeline results, before the reviewer data was analysed.
- **Effect:**
  - Exact methods suit the N; asymptotic McNemar would be invalid.
  - Changing the outcome from FNR to per-pair correctness changes what the test measures, and is disclosed here.
  - H0/H1 are **unchanged**, but no confirmatory test is possible at this N. All comparisons are exploratory.

---

### D15. Ethics and consent
- **Actual:** no institutional ethics review and no written consent form. Reviewers R1 and R2 were asked informally, were told the purpose of the study and how their responses would be used, and agreed. Their identities are not recorded in any artifact.
- **Why:** reviewers were recruited from the researcher's personal and professional circle at short notice.
- **When:** constraint.
- **Effect:** the paper states this plainly. There is no signed record of consent. Reviewers could have felt social pressure to participate, and they knew the researcher.

### D16. Use of generative AI
- **V2 code:** produced by four chat services from the single prompt in `prompts/refactor_prompt.txt`, with no human editing. Model identification is partial (D3).
- **Research process:** an LLM assistant helped audit flagged pairs, improved and corrected the analysis and pipeline scripts, and edited the language and formatting of the paper. Findings rest on execution evidence (oracle logs, witnesses), not on the assistant's judgement alone.
- **Effect:** possible bias in the audits and the coding cannot be excluded. There was a single human coder.

## 7. Kept as planned

- The main research question, H0 and H1, unchanged.
- Within-subject design: the same pairs go to both conditions.
- FNR as the primary outcome.
- EvoSuite and Daikon as the treatment's core tools.
- Manual verification of every false negative, as Assignment 8 planned for Sub-RQ1/3.
- Reproducibility artifacts:
  - V1/V2 files;
  - the prompt;
  - EvoSuite and Daikon settings in `run_single.sh`;
  - seeds (EvoSuite 42, panel 20261210);
  - analysis scripts;
  - anonymised response format.
