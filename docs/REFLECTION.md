# Reflection

Written after implementation, review and the keyless system check (2026-12-19). Live runs (T-14) and prompt
experiments (T-15) have not happened, because no API key was available. So nothing here judges the real
model's output quality. Where a claim depends on that, it is marked.

## What worked well

- **Contract-first, then parallel agents.** Stage 1 landed every shared type, signature and stub (T-01),
  so up to four coding agents could then work in separate git worktrees and compile against real code
  rather than guesses. Each merge was a cherry-pick onto `main`, followed by a full verify and a push. The
  history has one commit per task (`T-xx: …`) plus focused `fix:` and `refactor:` commits
  ([IMPLEMENTATION_PLAN](IMPLEMENTATION_PLAN.md#execution-summary), [AI_LOG](AI_LOG.md)).
- **Challenging the plan before coding.** An independent plan-review agent found 3 blockers and 6 major
  issues in plan r1. Examples: T-09 needed T-07's files, `main()` had two owners, and the synthetic
  fixtures were labelled "recorded". Each of these would have cost a rework cycle mid-implementation
  ([IMPLEMENTATION_PLAN revision log](IMPLEMENTATION_PLAN.md#revision-log)).
- **Tests and reviewers caught real bugs, not style nits:**
  - `SchemaShapeTest` caught that the SDK emits schema properties alphabetically, which would have put
    stories before the grounded summary and silently undone quote-first grounding (D-15; SDD §17.2).
  - The AI-integration reviewer failed the adapter for undocumented SDK calls and unpinned prompt files.
  - The final review found:
    - a catch-all that turned our own bugs into retryable AI errors;
    - PDF decompression exposure;
    - a CI eval at `--min-score=0` that could never fail;
    - unescaped model text in `stories.md`.

  All of them were fixed ([AI_LOG "Mistakes caught"](AI_LOG.md#mistakes-caught)).
- **Grounding validation as a product feature.** Quote checks, id checks and the injection tripwire turn
  "trust the model" into findings a reviewer can see next to the result. On the hand-written fixtures,
  every quote (including the PDF-extracted ones) resolves `VERIFIED`, and the generic fixture's invented
  quotes resolve `NOT_FOUND`. Whether real model quotes verify as well is **pending T-14**
  ([TESTING](TESTING.md#negative-checks)).
- **Mock mode.** With no key, the whole product runs: UI, API, CLI, eval and all 331 automated tests. The
  same SHA-256 fixture key works across upload, paste, sample and CLI. The end-to-end container check passed
  without a key ([TESTING](TESTING.md#end-to-end-system-check)).
- **CI as an independent check.** The eval gate now fails the build below 1.0. The first CI runs caught a
  test that read the process environment (`APP_AI_MODE=mock` in CI) and passed only locally.

## What didn't work, or isn't done

- **The LOC budget.** Core is 1,316 lines against a ~530 budget, and supporting code is 1,656 against ~540.
  The design estimate was off by about 2.5×. Java records with schema descriptions, error mapping and
  config validation cost more than budgeted. The decision was to report this honestly, not to cut MUST or
  SHOULD features ([README](../README.md#lines-of-code), [SDD §16](SDD.md#16-loc-budget-d-10)).
- **No live runs yet.** The live client is tested only against WireMock. Two things are still unknown:
  whether the real API accepts the structured-outputs beta next to the fallbacks beta (SDD §17.2), and how
  real output scores against the rubrics. T-14 (about $1) answers both. T-15's prompt experiments (E1–E3)
  depend on it ([PROMPTS](PROMPTS.md#iteration-log)).
- **Rubric keyword brittleness.** Writing the T-17 fixtures exposed that S1-03 ("scheduled transfers are
  MUST") applies to *every* story matching `recurring|scheduled`. So a legitimate SHOULD story whose
  title, goal or description mentions "scheduled" (say, "pause a scheduled transfer") would fail it. Regex
  rubrics are deterministic and cheap, but they encode wording, not meaning. The rubric was not edited to
  fit the fixtures.
- **PDF decompression is still heap-bound.** The review fix caps pages at 500 and bounds PDFBox's scratch
  cache to 64 MB in main memory. But stream decompression during text extraction still uses the heap, so
  a crafted file under 5 MB can still demand a lot of memory. A hard fix would need extraction in a
  separate, memory-limited process, or a decompressed-size guard.
- **The UI was not browser-tested.** It was verified through the API calls it makes, the HTML and JS it
  serves, and 24 component tests. No one clicked through it in a real browser, and there is no screenshot.

## What I'd improve

In priority order:

1. **Run T-14**: record real responses, replace the hand-written fixtures, and record the measured scores,
   latency and cost honestly. Then T-15: E1 (v0 vs v1 ablation), E2 (effort low vs medium) and E3
   (fix-forward on any failing check).
2. **Make rubric checks scope-aware**: for example, `story_priority` on the *best-matching* story instead of
   every match. Use an LLM-as-judge only as a complement.
3. **Harden PDF extraction** against decompression bombs (a process or memory limit).
4. **Browser-test the UI** (Playwright) and add the screenshot.
5. **Trim LOC where it doesn't buy evidence.** The models and the API/CLI layer are the largest overruns.

## Trade-offs made

| Trade-off | Chosen | Given up | Decision |
|---|---|---|---|
| One call vs a two-step pipeline | One structured-output call with requirements before stories | The chance to inspect or edit extracted requirements before stories are written; in-code validation reports problems but cannot repair them | D-13 |
| Structured outputs vs tool use | Structured outputs bound to a Java record | Nothing material: Opus 5.5 rejects forced `tool_choice` | D-13 |
| Local PDF extraction vs native PDF input | PDFBox text, sent as text | Scanned or image-only PDFs, which are rejected with a 422 | D-14 |
| In-code quote verification vs API citations | Normalized substring and fuzzy matching in code | API-native citations, which are incompatible with structured outputs | D-14, D-15 |
| All fields required vs optional | `""` and `[]` for "none" | Slightly noisier JSON; needed because strict schemas cap optional fields at 24 | D-15 |
| Annotate vs repair model output | Validation flags problems and never mutates the result | Automatic cleanup, such as dropping unknown ids or renumbering duplicates | SDD §1.4, §9 |
| No retry on `max_tokens` | A clear 502 with advice | A possible success on retry; a doubled limit risks the non-streaming timeout | SDD §7.4 |
| Deterministic rubric vs LLM-as-judge | Regex checks over structured output | Judging wording quality; covered by manual review instead | D-16, D-17 |
| Mock mode with canned fixtures | Reviewers can run everything without a key | Mock output for an unknown input is a generic placeholder, not a real analysis; the sample fixtures are hand-written until T-14 | D-07, D-20 |
| Java + React vs a smaller stack | The developer's chosen stack, one container | LOC: 1,316 core and 1,656 supporting (measured), far above the brief's 200–500 guidance; reported honestly, no MUST/SHOULD feature cut | D-02, D-03, D-10, SDD §16 |
| Stateless, no persistence | Simple request → response | History, sharing and team use | D-09 |
| Non-streaming call | Simpler client and UI; a spinner with elapsed time | Progressive output during a 20–60 s call (estimate) | D-13, D-17 |
| Docker-first | One-command reviewer path with no JDK needed | A slower first build | D-08 |

## Future work

From SDD §17.3:

- **Two-step pipeline:** extract and verify requirements first, then generate stories only from verified
  ones.
- **Repair turn:** one follow-up call listing unverified quotes or unknown ids, asking for corrected JSON.
- **Native PDF input** for scanned documents (`Base64PdfSource`).
- **API citations** once they work alongside structured outputs.
- **Streaming progress** in the UI.
- **Editable stories** in the UI.
- **Jira/Linear** export or API integration.
- **Multi-document input.**
- **LLM-as-judge** as a complement to the deterministic rubric.
- **Persistence and auth** for team use.
