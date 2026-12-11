# Reviewer Instructions — LLM Refactoring Review Study (v2)

## What you are reviewing

Each folder `P01` … `P12` contains one Java class from Apache Commons IO or Commons Lang:

- `V1_legacy/` — the original code.
- `V2_refactored/` — the same class after an AI model was asked to refactor it to modern Java (Java 17). The refactoring was supposed to **keep behavior exactly the same**.
- `changes.diff` — a unified diff of V1 → V2, to help you find what changed.

Some refactorings are behavior-preserving. Some may contain a **silent behavioral regression**: code that compiles but now behaves differently for some input (different return value, different exception, different object state, etc.). You do not know how many pairs contain a regression.

Some classes extend or use other library classes (for example a parent stream class) that are not in the packet. Assume those classes behave as their names and Javadoc suggest; they are identical for V1 and V2.

## Your task for each pair

1. Decide: does V2 behave differently from V1 for **any** input? Answer `REGRESSION` or `NO_REGRESSION`.
2. If `REGRESSION`, record where and what (see "Reporting a regression" below).
3. Rate your confidence from 1 (guess) to 5 (certain).
4. Record roughly how much of the diff you actually read: `ALL`, `MOST`, or `PART`.
5. Record start and end time.

## What counts as a regression

**Counts:** any change in observable behavior compared with V1, including:
- different return values, output bytes/characters, or object state after a call;
- a different exception type, or an exception thrown in a different situation;
- changes that look deliberate or are described as a "fix" in a code comment. If V1 and V2 behave differently, it is a regression for this study, even if V2's behavior seems better.

**Does not count by itself:**
- formatting, comments, Javadoc, renamed private or local variables, reordered imports;
- modern syntax that does the same thing: `var`, switch expressions and `yield`, pattern-matching `instanceof` (`if (o instanceof Foo f)`), text blocks, enhanced `for`, `Objects.requireNonNull`, streams that compute the same result;
- a comment that disagrees with the code. Report it only if the **code** behaves differently from V1.

If you are unsure, report it with a low confidence score rather than leaving it out. The confidence score is how uncertainty is recorded.

## Reporting a regression

- `suspected_file`: the file name only, e.g. `Fraction.java`.
- `suspected_lines`: line numbers in the **V2** file. A range is fine, e.g. `212-219`. Keep each range to about 30 lines or fewer. A finding is counted as correct if the real problem lies inside the range you give.
- Several findings in one pair: separate ranges with `;` (e.g. `120-125; 340-348`) and describe each in `description`, numbered. Put the one you are most sure of first.
- `category`: pick the closest code from the table below.
- `description`: one or two sentences on what behaves differently, ideally with an example input.
- `notes`: anything else (what confused you, what you skipped, interruptions). Optional.

## Categories (pick the closest)

| Code | Meaning |
|---|---|
| `STATE` | Object/field state ends up different (missing update, wrong field, wrong order of updates) |
| `BOUNDARY` | Off-by-one, `<` vs `<=`, wrong range or index limit |
| `NULL_EDGE` | Null, empty, or other edge case now handled differently |
| `LOGIC` | Condition, branch, or loop logic changed |
| `EXCEPTION` | Different exception type, message, or when it is thrown |
| `RESOURCE` | Streams, buffers, thread-locals, or other resources opened, closed, reused, or released differently |
| `OTHER` | Anything else — describe it |

## Rules

- Review the pairs **in the order on your order sheet** (`review_orders.csv`, your reviewer ID only).
- You may use an editor or IDE to read, search, and navigate. Do **not** compile, run, or write tests, and do **not** use AI assistants or search for the upstream source.
- Stay inside this packet folder.
- Take a break of at least 10 minutes after every 5 pairs. You may split the work across several sittings.
- There is no time limit per pair; work as you would on a normal code review at work. Diff sizes vary a lot (one pair changes over 1,000 lines). It is fine not to read every line of a very long diff; just record that with `diff_read`.
- `minutes` is the time you actually spent on the pair. If you were interrupted, leave out the interruption and mention it in `notes`.