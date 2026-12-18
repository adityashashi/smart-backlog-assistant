---
paths:
  - "backend/**/ai/**"
  - "backend/**/prompts/**"
  - "backend/**/validation/**"
---

# Claude call, prompts and validation

These paths carry the product's promise: grounded stories, questions instead of invention, documents as data.
Spec: SDD §7 (call), §8 (prompts), §9 (validation), §11.1 (logs). SDK facts: `docs/research/01-anthropic-java-sdk.md`.

## The call (`LiveBacklogAiClient`, SDD §7.3–§7.4)

- Exactly one non-streaming call on the **beta** path (`client.beta().messages().create(...)`), because
  server-side fallbacks exist only there. Copy builder chains from SDD §7.3; every identifier comes from research
  01. Where a call is marked UNVERIFIED and does not compile, apply that item's listed fallback and record it.
- Structured output is class-based: `StructuredOutputConfig.<BacklogResult>builder().effort(...).format(BacklogResult.class)`.
  Tool use is not an option: Opus 5.5 rejects a forced `tool_choice`, and the model gets no tools at all.
- The request omits `thinking` (adaptive on Opus 5.5; disabling it is a 400), `temperature`/`topP`/`topK` (400 on
  API 2026-10-21), any assistant prefill (400) and citations (incompatible with structured outputs). Say so in a
  one-line comment where the request is built; reviewers look for that reasoning.
- The system prompt is one text block with one ephemeral `cacheControl` and is byte-identical on every call
  (no timestamps, no ids) so the cache hits.
- Read the stop reason before `.text()`: `REFUSAL` → `analysis-refused`, `MAX_TOKENS` → `ai-output-truncated`.
  Never retry on `max_tokens`. Map SDK exceptions most-specific-first per the SDD §7.4 table.
- `AnthropicInvalidDataException.getMessage()` contains the model's JSON: log the class name only.

## Prompts (SDD §8)

- `system-v1.txt` is the SDD §8.1 text byte for byte; `system-v0.txt` is the §8.4 control; `user-v0.txt` equals
  `user-v1.txt`. Tests pin these.
- Released versions are immutable. A change is `system-vN+1.txt` + `user-vN+1.txt` through the `prompt-iteration`
  skill, with eval numbers in `docs/PROMPTS.md`.
- `PromptBuilder` substitutes placeholders in one pass over the **template** with `Matcher.quoteReplacement`, so
  `{{...}}` or a fake closing tag inside a document stays literal. Tag ids: 6 lowercase hex from `SecureRandom`,
  fresh per request, distinct for document and backlog.

## Mock mode (SDD §7.5)

- The fixture key is SHA-256 of normalized document text + `"\n\u0000\n"` + canonical backlog JSON. File name,
  prompt version and model stay out of the key so recordings survive prompt changes.
- Mock mode builds no `AnthropicClient`. A malformed fixture fails startup with the file name.

## Validation (SDD §9)

- `ResultValidator` is pure: it reads `BacklogResult`, source and backlog, and returns a `ValidationReport`.
  It never modifies or filters the result; renumbering ids or dropping stories would change meaning silently.
- Quote matching applies the seven §9.2 normalization steps to both sides, then exact containment (`VERIFIED`),
  then a sliding-window Jaccard ≥ `FUZZY_THRESHOLD` 0.85 (`FUZZY`), else `NOT_FOUND`. Under 3 tokens: `NOT_FOUND`.
- Each §9.1 warning code fires under exactly its stated condition, one warning per occurrence with its path.
- The injection tripwire annotates; the defence is the prompt's untrusted-content policy.

## Proving it

WireMock request assertions (SDD §14.1 AI adapter row), `SchemaShapeTest`, a test per §9.1 code, and a log test
that a known document sentence never appears. Then run `ai-integration-reviewer` and, for prompt or validation
changes, the mock eval (`run-eval`).
