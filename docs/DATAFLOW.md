# Data flow

> Status: implemented and tested (T-02 … T-10, plus the review fixes). The mock-mode log lines and status
> codes below have been observed in test runs and in the T-13 container check. The live `ai.call.*` lines
> are covered by WireMock tests and wait on T-14 for a real call.

Every entry point builds the same `AnalysisInput(documentName, documentBytes, pastedText, backlogName,
backlogBytes)` (SDD §5.2), so upload, paste, a sample picked in the UI and the CLI all run identical code
and hit the same mock fixture. Every log line carries a request id: an incoming `X-Request-Id` when it is
valid, otherwise a UUID; `cli-<hex>` in the CLI and `eval-<sample>` in eval runs.

## (a) UI upload to response

```mermaid
sequenceDiagram
  actor User
  participant UI as React UI
  participant API as AnalyzeController
  participant P as AnalysisPipeline
  participant IN as DocumentReader and BacklogParser
  participant PB as PromptBuilder
  participant AI as BacklogAiClient
  participant C as Claude Messages API
  participant V as ResultValidator
  User->>UI: choose file or paste text, optional backlog, click Analyze
  UI->>API: POST /api/analyze multipart document or text, backlog
  API->>API: exactly one of document or text, else 400 invalid-request
  API->>P: run AnalysisInput
  P->>IN: parse_input: detect type, PDFBox extract, normalize, limits
  IN-->>P: SourceDocument or 413, 415, 422
  P->>IN: parse_backlog: lenient parse, id checks, canonical JSON
  IN-->>P: Backlog or 400 invalid-backlog, 413
  P->>PB: build_prompt with random tag ids
  PB-->>P: AiRequest with system prompt, user message, fixture key
  P->>AI: ai_call AiRequest
  alt live mode
    AI->>C: one Messages call, structured output bound to BacklogResult
    C-->>AI: JSON text block, usage, stop reason
    AI->>AI: refusal to 422, max_tokens to 502, SDK errors to 502, 503, 504
  else mock mode
    AI->>AI: look up fixture by SHA-256 key, else generic.json
  end
  AI-->>P: BacklogResult, usage, model, stop reason
  P->>V: validate: quotes, ids, caps, injection
  V-->>P: ValidationReport, result unchanged
  P-->>API: AnalysisResponse with result, validation, meta
  API-->>UI: 200 JSON or RFC 9457 ProblemDetail
  UI-->>User: summary, story cards, badges, meta footer, downloads
```

## (b) CLI run

```mermaid
sequenceDiagram
  actor Dev as Developer
  participant S as scripts/run-cli.sh
  participant J as java -jar, cli profile
  participant R as CliRunner
  participant P as AnalysisPipeline
  participant FS as out directory
  Dev->>S: --input=... --backlog=... --out=out/sample-1
  S->>S: local JDK 25 if present, else docker compose run
  S->>J: args plus --spring.profiles.active=cli
  J->>R: ApplicationRunner, no web server
  R->>R: validate args, missing input, unknown option or bad path gives exit 2
  R->>P: run AnalysisInput built from the files
  P-->>R: AnalysisResponse or AppException
  alt success
    R->>FS: result.json, stories.md, run-log.txt, mock-fixture.json in live mode keyed by meta.fixtureKey
    R-->>Dev: stage lines and final summary line, exit 0, or exit 1 if writing the output fails
  else failure
    R-->>Dev: ERROR slug: detail on stderr, no partial files, exit 1, 3 or 4
  end
```

## (c) Eval run

```mermaid
sequenceDiagram
  actor Dev as Developer or CI
  participant R as CliRunner
  participant E as EvalRunner
  participant P as AnalysisPipeline
  participant RE as RubricEvaluator
  participant FS as out/eval
  Dev->>R: --eval --out=out/eval --min-score=1.0
  R->>E: run in the current mode
  E->>E: load samples/rubrics/*.json, bad rubric gives exit 1
  loop each sample
    E->>P: run sample document and backlog
    P-->>E: AnalysisResponse
    E->>RE: score required and advisory checks
    RE-->>E: per-check passed and detail, score = required passed / required total
    E->>FS: sample-id/result.json and stories.md
  end
  E->>FS: eval-report.md and eval-report.json
  E-->>Dev: table on stdout, exit 0, or 5 if any sample is below min-score
```

## Stage by stage

HTTP statuses are RFC 9457 slugs from SDD §5.3. CLI exit codes follow SDD §5.4: any 4xx `AppException` is
exit 3, any 5xx AI failure is exit 4, `internal-error` is exit 1.

| # | Stage | Input | Output | Component | Failure modes (HTTP · exit) | Log line (INFO unless noted) |
|---|---|---|---|---|---|---|
| 0 | Intake | Multipart parts, sample id, or CLI args | `AnalysisInput` | `AnalyzeController`, `CliRunner` | Neither or both of document/text: 400 `invalid-request` · missing `--input`, an unknown option or a nonexistent path: exit 2. Unknown sample: 404 `sample-not-found`. Multipart over limit: 413 `input-too-large`. Blank pasted text: 422 `empty-document` | `request.received endpoint= source= docName= docBytes= backlogBytes=` |
| 1 | `parse_input` | Document bytes or pasted text | `SourceDocument` (normalized text, format, pages, SHA-256) | `DocumentReader`, `TextNormalizer` | Bad extension, magic mismatch, invalid UTF-8 or NUL: 415 `unsupported-file-type` · 3. Empty: 422 `empty-document` · 3. Corrupt or scanned PDF: 422 `unreadable-pdf` · 3; an encrypted PDF gets the same slug with a detail saying it is password-protected. Over 5 MB, 150,000 chars or 500 PDF pages (checked before extraction; PDFBox scratch memory capped at 64 MB): 413 `input-too-large` · 3 (never truncated) | `input.parsed format= pages= chars= sha= ms=` |
| 2 | `parse_backlog` | Backlog bytes or none | `Backlog` + canonical JSON | `BacklogParser` | Not JSON (line/column given), wrong root, missing `id`/`title`, duplicate id: 400 `invalid-backlog` · 3. Over 1 MB or 200 items: 413 · 3 | `backlog.parsed items= ms=` (or `items=0 source=none`) |
| 3 | `build_prompt` | `SourceDocument`, `Backlog` | System prompt, user message, tag ids, fixture key | `PromptBuilder`, `AnalysisPipeline` | Missing prompt file fails startup. Unknown placeholder (a bug): 500 `internal-error` · 1 | `prompt.built promptVersion= systemChars= userChars= ms=` |
| 4 | `ai_call` | `AiRequest` | `AiResponse` (result, usage, model, stop reason, fallback flag) | `LiveBacklogAiClient` or `MockBacklogAiClient` | Only SDK exceptions are mapped; any other exception is our bug and becomes 500 `internal-error` · 1. Refusal: 422 `analysis-refused` · 3. Too large for the API: 413 · 3. `max_tokens`: 502 `ai-output-truncated` · 4. Unparseable or missing text: 502 `ai-output-invalid` · 4. 401/403: 502 `ai-auth-failed` · 4. 400/404/422: 502 `ai-request-rejected` · 4. 429 after retries: 503 `ai-rate-limited` (+`Retry-After`) · 4. 5xx/IO: 503 `ai-unavailable` · 4. Timeout: 504 `ai-timeout` · 4 | `ai.call.start …`, `ai.call.done messageId= servedBy= stop= fallbackUsed= in= out= cacheWrite= cacheRead= ms=`; mock: `ai.mock.hit fixture= key=` or WARN `ai.mock.miss`; ERROR `ai.call.failed type= exception= status= anthropicRequestId= ms=` |
| 5 | `validate` | `BacklogResult`, `SourceDocument`, `Backlog` | `ValidationReport` (status, quote checks, unknown refs, injection, warnings) | `ResultValidator`, `QuoteMatcher` | None. Findings are warnings and status `WARN`; exit stays 0 | `validation.done status= requirements= verified= fuzzy= notFound= unsupportedStories= unknownRefs= warnings= injectionSuspected= injectionReported= ms=` |
| 6 | Respond / write | All of the above | `AnalysisResponse` as JSON 200, or CLI files | `AnalysisPipeline`, controller, `CliRunner`, `MarkdownRenderer` | Anything unmapped: 500 `internal-error` (generic detail, no stack trace) · 1. CLI output write failure (after a successful analysis): exit 1 | `analysis.done stories= duplicates= conflicts= gaps= openQuestions= costUsd= totalMs=`; CLI `cli.done out= files= exit=`; WARN `request.rejected type= status=` / ERROR `request.failed` |
| 7 | Eval scoring | `AnalysisResponse` per sample, rubric | Score, check results, reports | `EvalRunner`, `RubricEvaluator` | Unknown check type or missing parameter: exit 1. Sample below `--min-score`: exit 5 | `eval.sample id= mode= required= advisory= score= result=`, `eval.done samples= passed= minScore= exit=` |

`meta.stages[]` repeats the stage lines (without `ms`) so the UI footer shows the same trace, and
`meta.fixtureKey` carries the §7.5 key. `run-log.txt` holds the run's own INFO/WARN log lines, then the
summary line. Validation warning codes: `NO_REQUIREMENTS`, `QUOTE_NOT_FOUND`, `UNSUPPORTED_STORY`,
`UNKNOWN_REFERENCE`, `DUPLICATE_ID`, `TOO_MANY_STORIES`, `AC_COUNT`, `EMPTY_AC_FIELD`,
`PRIORITY_INFLATION`, `INJECTION_NOT_REPORTED` (SDD §9.1).

## Untrusted data and containment

Documents and backlogs are written by third parties, and the samples contain real prompt-injection
attempts (a pasted Zendesk comment, an imported doc comment, a bot message). The model's output is
treated as untrusted too.

| Untrusted data | Enters at | Containment |
|---|---|---|
| Document text | Upload, paste, CLI | Size and type limits before any model call (413/415, never truncated). Wrapped in `<source_document id="…">` with 6 random hex chars per request, so the content cannot forge a closing tag. The system prompt's `<untrusted_content_policy>` says it is data, not instructions, and tells the model to report embedded instructions as open questions. The regex tripwire flags phrases such as "ignore previous instructions" and checks that the model reported them (`INJECTION_NOT_REPORTED`). Never logged; only its SHA-256 prefix and counts are logged |
| Backlog JSON | Upload, CLI | Strict id checks; re-serialized as canonical pretty JSON, so JSON escaping delimits every string; wrapped in an id-tagged `<existing_backlog>`; titles and descriptions are scanned by the tripwire; never logged |
| Placeholder-like text in either | Any | Single-pass templating over the template only, with `Matcher.quoteReplacement`, so `{{BACKLOG_JSON}}` inside a document is never expanded (SDD §8.2) |
| Filenames | Upload, CLI | Every character outside `[A-Za-z0-9._ -]` becomes `_`, max 100 chars; used for display only, never as a path |
| `X-Request-Id` header | HTTP | Accepted only if it matches `[A-Za-z0-9._-]{1,64}`, otherwise replaced with a UUID |
| Model output | Claude API | Schema-bound by structured outputs; stop reason checked before parsing; quotes, ids and counts verified in code; findings are annotated, never silently fixed; React escapes every string (no `dangerouslySetInnerHTML`); the Markdown export escapes table pipes, `<`, `>` and entity-starting `&`, and breaks `javascript:`, `vbscript:` and `data:` links. Parse-error messages, which contain the model JSON, are never logged |
| API key | Environment only | Only its presence is kept (`AiConfig`, `@Value`); the SDK reads it itself. Never logged, returned or written to a file; `.env` is git-ignored |
