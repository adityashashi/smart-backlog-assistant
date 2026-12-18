# Reflection

> Status: skeleton. "What worked well" and "What I'd improve" are written in T-16 from evidence gathered
> in the live runs and experiments (T-14, T-15). The trade-offs below are already known because they
> follow from the binding decisions in [`research/00-decisions.md`](research/00-decisions.md).

## What worked well

> pending T-16

To be filled with evidence: eval scores (TESTING.md), quote-verification rates, whether the injection
and ambiguity traps held, what the prompt experiments showed (PROMPTS.md), and how the agentic workflow
performed (AI_LOG.md "Mistakes caught").

## What I'd improve

> pending T-16

To be filled from failed rubric checks, manual-review findings and any unverified items that needed their
fallback (SDD §17.2).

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
| Mock mode with recorded fixtures | Reviewers can run everything without a key | Mock output for an unknown input is a generic placeholder, not a real analysis | D-07, D-20 |
| Java + React vs a smaller stack | The developer's chosen stack, one container | LOC: about 1,070 total and 530 core (estimate), above the brief's 200–500 guidance; reported as a core/supporting split | D-02, D-03, D-10 |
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
