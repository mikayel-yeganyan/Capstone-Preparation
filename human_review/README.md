# Human Review Arm (Baseline Condition)

Manual code review baseline for the MRQ (pipeline FNR/FPR vs. manual review).

## Layout

```text
human_review/
├── panel/                      # Researcher-only. Do NOT give to reviewers.
│   ├── panel_manifest.csv      # pair_id -> class, size, number of changed lines
│   └── UNBLINDING_KEY.csv      # pair_id -> module_id, model
├── packet/                     # Everything a reviewer receives
│   ├── INSTRUCTIONS.md
│   ├── review_form_template.csv
│   ├── review_orders.csv       # Per-reviewer seeded presentation order
│   └── P01 … P12/              # V1_legacy/, V2_refactored/, changes.diff
└── responses/                  # Researcher-only; reviewers return R<n>.csv, researcher files it here
    └── R<n>.csv                # reviewer responses (one row per pair)
```

## Panel selection (pre-registered)

`scripts/sample_panel.py`, seed `20261210`, run before any review data existed and without looking at pipeline results:

- One refactored variant per module (12 pairs), models balanced 3 per model (chatGPT, claude, deepseek, gemini).
- Pair IDs and each reviewer's order are shuffled from the same seed.
- The LLMs' own change summaries (`refactored/<model>/<project>/Meta/*.txt`) are deliberately **excluded** from the packet. Reviewers see code only.
- SHA-256 of `UNBLINDING_KEY.csv` at generation: `E7559A72E02C5BD2C5E68565F9EC35674B854C919A5EBFFCADD922A4655C01F1`

Regenerate with `python3 scripts/sample_panel.py` (deterministic; overwrites only `P01`–`P12`, the manifest, the key, and the order sheet).

## Instrument revision log

| Version | Change | Reason |
|---|---|---|
| v1 | Initial instructions, form, informal consent. | — |
| v2 | Instructions rewritten: where to save/return the form; file-name-only `suspected_file`; ≤30-line ranges, `;` for several findings, "inside the range" rule stated; deliberate-looking fixes count as regressions; comment/code mismatches only count if code differs; full list of equivalent modern syntax (incl. pattern-matching `instanceof`, `yield`); "if unsure, report with low confidence"; note that superclasses outside the packet are unchanged; `minutes` excludes interruptions. Added `RESOURCE` category. Form: added `diff_read` (`ALL`/`MOST`/`PART`). Consent: says how to give and return consent. | Decided before any review and without looking at pipeline or ground-truth results. Panel, pair contents, and seeds unchanged. |

Known limitation kept on purpose: pair P06 has a very large diff (~1,000 changed lines). It was not trimmed, because that would alter the pre-registered panel. `diff_read` records how much of it each reviewer read.
