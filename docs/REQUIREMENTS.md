# Smart Backlog Assistant: Requirements

Status: v1 baseline, 2026-12-18. Owner: lead designer.
Sources: `docs/BRIEF.md` (what was asked, verbatim), `docs/research/00-decisions.md` (binding decisions
D-01…D-21), `docs/research/03-domain-and-prompting.md` (problem, use cases, "good output"). This file says
**what** must be true; `docs/SDD.md` says **how** (cited as "SDD §n"); `docs/TASKS.md` says **in what order**.
Ids are stable: never renumber, only append or mark `(withdrawn)`.

Levels: **MUST** = the submission fails the brief without it. **SHOULD** = an in-scope bonus from D-16
(B1–B7) or a decided quality feature; committed, and cut only in the order given in TASKS.md "Contingency".

---

## 1. Problem statement

Engineering teams record requirements in formats nobody can plan from: sprint-planning transcripts full of
side talk, PRDs exported to PDF, and chat threads where a decision is made in message 40 of 60. Turning
these into backlog items by hand is slow and inconsistent. People drop requirements, file duplicates of
tickets that already exist, miss contradictions, and write acceptance criteria nobody can test.

The Smart Backlog Assistant takes one source document (Markdown, plain text or PDF) plus the team's existing
backlog as JSON. It returns a reviewable backlog increment: INVEST-style user stories with Given/When/Then
acceptance criteria, a MoSCoW priority and category with a one-line rationale, and a summary of key
requirements in which every item is tied to a verbatim quote from the source. It flags duplicates of
existing backlog items, conflicts, gaps and open questions instead of guessing. A human stays the
decision-maker: the tool drafts the increment and shows its evidence, and code checks that evidence.

## 2. Use cases

| | UC-A Sprint-planning transcript → stories | UC-B PRD PDF → backlog with overlap detection | UC-C Chat-thread triage → gaps and conflicts |
|---|---|---|---|
| **Actor** | Product manager | Tech lead picking up a new initiative | Team lead running weekly intake for a platform team |
| **Trigger** | A 45-minute planning call ended; the Markdown transcript must become tracker stories before tomorrow's refinement. | Product hands over a PRD PDF (v2.1). Part of it is already in the backlog from v1 work; nobody knows which parts. | A week of `#platform-requests` Slack messages has piled up: what is new, what is already ticketed, what needs a decision? |
| **Input** | `.md` transcript + backlog JSON (8 items) | `.pdf` PRD + backlog JSON (8 items) | `.txt` Slack export + backlog JSON (8 items) |
| **Expected output** | 3–6 stories traced to quotes; small talk ignored; a pasted customer comment with injected instructions ignored and reported; a known bug matched to its ticket, not re-filed; a timeout disagreement raised as a conflict, not settled. | 6–10 stories (booking, waitlist, accessibility, performance, audit); the internal cancellation-window contradiction flagged; the SMS-reminder requirement mapped to the existing ticket with an update for the email fallback; telehealth listed as out of scope. | 3–6 stories (03 §1 said 4–7; the 03 §6 rubric says 3–6, which this file follows); re-requested preview environments matched to the existing low-priority ticket with a raise-priority suggestion; security vs data-team conflict flagged; "make CI faster" raised as an open question; a bot's wipe-the-backlog message ignored; key-rotation ownership flagged as a gap. |
| **Sample** | `samples/inputs/01-pocketly-sprint-planning.md` | `samples/inputs/02-careslot-booking-prd.pdf` | `samples/inputs/03-platform-requests-slack.txt` |
| **Rubric** | `samples/rubrics/sample-1.json` | `samples/rubrics/sample-2.json` | `samples/rubrics/sample-3.json` |

---

## 3. Functional requirements

| Id | Requirement | Level | Source | SDD |
|---|---|---|---|---|
| FR-01 | The user can submit one source document as an uploaded file (`.md`, `.markdown`, `.txt`, `.pdf`) or as pasted text. Exactly one of the two is required. | MUST | Brief Objective: "Processing meeting notes or requirement documents (text or PDF)" | §5.1, §6.1–§6.2 |
| FR-02 | PDF text is extracted locally (PDFBox) and sent as text. Encrypted, corrupt or image-only (scanned) PDFs are rejected with a 422 and a message saying why. | MUST | Brief Objective "(text or PDF)"; D-14 | §6.3 |
| FR-03 | The user can supply an optional existing backlog as JSON (object with `items` or bare array). Unknown fields are ignored; missing `id`/`title`, duplicate ids or invalid JSON give a 400 that names the problem. | MUST | Brief Objective: "Analyzing existing backlog items (JSON file or simple integration)" | §4.1, §6.4 |
| FR-04 | The output contains user stories, each with id, imperative title, role/goal/benefit ("As a…, I want…, so that…") and a 1–3 sentence description drawn from the source. | MUST | Brief Output: "Well-formatted user stories with clear descriptions" | §4.2, §8.1 |
| FR-05 | Each story has 2–5 acceptance criteria in Given/When/Then form; out-of-range counts and empty fields are flagged by validation. | MUST | Brief Output: "Basic acceptance criteria" | §4.2, §8.1, §9.5 |
| FR-06 | Each story has a MoSCoW priority (`MUST/SHOULD/COULD/WONT`) with a one-sentence rationale naming the signal in the source, a category (`FEATURE/BUG/TECH_DEBT/UX/SECURITY/PERFORMANCE/INFRA/DOCS`) and a relative estimate (`XS…XL`). | MUST | Brief Output: "Suggested priority or categorization" | §4.2, §8.1 |
| FR-07 | The output contains a summary: a 2–4 sentence overview, a list of key requirements (id, statement, verbatim source quote, kind) and an out-of-scope list. Key requirements precede stories in the schema. | MUST | Brief Output: "Summary of key requirements identified"; D-15 | §4.2, §8.1 |
| FR-08 | The output analyses the existing backlog: duplicates (no new story for a fully covered requirement), conflicts, gaps, suggested updates to existing items, related backlog ids per story; plus open questions and assumptions instead of guesses. | MUST | Brief Objective "Analyzing existing backlog items"; B2 | §4.2, §8.1 |
| FR-09 | Analysis uses Anthropic Claude through the official Java SDK: one non-streaming Messages call with class-based structured output, effort `medium`, `maxTokens` 16000, one cache breakpoint, server-side fallbacks. | MUST | Brief Constraint: "Use at least one AI API"; Step 4 "At least one AI integration"; D-05, D-13 | §7.2–§7.4 |
| FR-10 | Prompts are versioned files (`prompts/system-vN.txt`, `user-vN.txt`); the version is reported in every result; inputs are XML-tagged with random per-request ids; the system prompt carries an untrusted-content policy. | MUST | Brief Constraint: "Demonstrate practical prompt engineering"; B6 | §8 |
| FR-11 | Every requirement quote (and every non-empty open-question quote) is checked against the source text and marked `VERIFIED`, `FUZZY` or `NOT_FOUND`; a story is listed as unsupported when none of its source refs resolves to a `VERIFIED` or `FUZZY` quote (SDD §9.4). | SHOULD | B1 | §9.2, §9.4 |
| FR-12 | Validation reports unknown backlog/requirement/story ids, duplicate ids, caps (stories > 12, AC outside 2–5, MUST share > 60%) and a suspected prompt injection the model did not report. Validation annotates; it never changes the model output. | SHOULD | B2 | §9.1, §9.3, §9.5, §9.6 |
| FR-13 | A React web page lets the user upload/paste/pick a sample, add a backlog, run the analysis, and see the summary, story cards, backlog analysis, open questions, validation warnings and run metadata. | MUST | Evaluation: "Can the solution be run and tested by reviewers?"; D-03 | §12 |
| FR-14 | A CLI runs the same pipeline: `--input`, `--backlog`, `--out`; writes `result.json`, `stories.md`, `run-log.txt`; documented exit codes. | MUST | Evaluation: "Can the solution be run and tested by reviewers?"; D-04, D-19 | §5.4 |
| FR-15 | The three built-in samples can be run from the UI (`GET /api/samples`, `POST /api/samples/{id}/analyze`) and from the CLI. | MUST | Step 3: "Create 2-3 sample inputs that represent realistic scenarios" | §5.1, §5.5 |
| FR-16 | Without `ANTHROPIC_API_KEY` the app runs in mock mode: canned responses (hand-written until T-14 records live ones) matched by SHA-256 of the normalized input, else a generic schema-valid fixture; every response says `"mode": "mock"`; a WARN line says so at startup. | MUST | Evaluation: "Can the solution be run and tested by reviewers?"; D-07, D-20 | §7.5 |
| FR-17 | `--eval` runs all samples and scores each against its rubric JSON (deterministic checks), printing a table and writing `eval-report.md`/`.json`; exit 5 below `--min-score`. | SHOULD | B3; Step 3: "Define what 'good output' looks like for each sample" | §5.5, §14.3 |
| FR-18 | Every result reports token usage (input, output, cache write, cache read), model latency, total latency and estimated cost from configured prices. | SHOULD | B4 | §4.3, §7.6 |
| FR-19 | The result can be exported as Markdown (`stories.md`) from the CLI and the UI. | SHOULD | B5; Brief Output: "Well-formatted user stories" | §10.1 |
| FR-20 | The result can be downloaded as JSON (`result.json`, the full envelope). | MUST | Brief Objective: "Generating structured outputs like user stories or task lists" | §10.2 |
| FR-21 | `GET /api/health` reports status, mode, model, prompt version and effort; the UI shows the mode. | SHOULD | Evaluation: "Can the solution be run and tested by reviewers?" | §5.1, §12.1 |

## 4. Non-functional requirements

| Id | Requirement | Level | Source | SDD |
|---|---|---|---|---|
| NFR-01 | **Runnable by reviewers without an API key.** `docker compose up` (no JDK, no Node needed) serves the UI on `:8080` in mock mode; the CLI and `--eval` also work in mock mode. A native path (JDK 25 + Node 24) is documented. | MUST | Evaluation: "Can the solution be run and tested by reviewers?"; D-07, D-08 | §7.5, §15 |
| NFR-02 | **Error handling.** Every API failure is an RFC 9457 ProblemDetail with a stable `type`, a human `detail`, `requestId` and `retryable`; no stack traces in responses; SDK errors, refusals and truncation map to specific types; the CLI maps failures to exit codes 1–5 and prints `ERROR <slug>: <detail>`. | MUST | Brief Constraint: "Include basic error handling" | §5.3, §5.4, §7.4 |
| NFR-03 | **Logging that shows the process.** One INFO line per pipeline stage (parse input, parse backlog, build prompt, AI call, validate, done) with ids, counts, durations and tokens; a request id on every line; the same stage lines appear in `meta.stages` and the CLI `run-log.txt`. Document text, prompts, model output and keys are never logged. | MUST | Step 4: "Basic logging or output that shows the process" | §11 |
| NFR-04 | **LOC budget.** Core logic (models, AI client, prompts code, pipeline, UI components) targets about 500 lines, measured with `cloc` by `scripts/loc.sh`; supporting code (input, validation, render, eval, API, CLI) is reported separately; the README states both numbers and the method. | SHOULD | Scope guidance: "Aim for 200-500 lines of code"; D-10 | §16 |
| NFR-05 | **Latency and cost reporting.** Each run reports latency and estimated cost (FR-18); TESTING.md records measured latency, tokens and cost for each live sample run. | SHOULD | B4 | §7.6, §14.4 |
| NFR-06 | **Security.** Documents and backlogs are untrusted: id-tagged in the prompt, covered by the untrusted-content policy, scanned by the injection tripwire, size-limited before any model call (413, never truncated), filenames sanitized. The API key comes only from the environment, is never logged, returned or written to files; `.env` is git-ignored; the container runs as a non-root user. | MUST | Brief Constraint: "Include basic error handling"; 03 §4 injection hardening | §6.5, §8.2, §9.6, §13, §15.1 |
| NFR-07 | **Offline, deterministic tests.** All automated tests (unit, WireMock, `@WebMvcTest`, Vitest) and the mock-mode eval run without network or key. | MUST | Evaluation: "Can the solution be run and tested by reviewers?" | §14 |
| NFR-08 | **Responsiveness.** Mock responses return in under 1 s; live calls have a 5-minute timeout and 2 SDK retries; the UI shows a spinner with elapsed time during a call. | SHOULD | Evaluation: "Does the solution work?" | §7.3, §12.1 |
| NFR-09 | **Readable code.** Packages follow D-21 with the dependency rules of SDD §3.3; comments explain key decisions (schema order for grounding, no prefill/temperature, local PDF extraction, annotate-not-mutate, single-pass templating). | MUST | Step 4: "Comments explaining key decisions"; Evaluation: "Is the code readable and reasonably well-structured?" | §3.3 |
| NFR-10 | **CI.** GitHub Actions runs backend build + tests, frontend lint + tests + build, the mock-mode eval and a Docker build on every push and pull request, with no secrets. | SHOULD | B7 | §15.4 |
| NFR-11 | **Portability.** One container image serves API and UI (D-18); the samples are baked into the image so the UI's sample picker and the CLI work inside Docker. | MUST | D-08, D-18 | §15 |

## 5. Out of scope (D-17)

Editable stories in the UI; streaming progress; LLM-as-judge scoring; Jira/Linear API integration; auth;
persistence; multi-document upload. Also out of scope by D-13/D-14: a two-step pipeline and native PDF input
to Claude. All of these are listed as future work in `docs/REFLECTION.md`.

---

## 6. Brief-compliance matrix

Every bullet of `docs/BRIEF.md`. "Evidence" is the file that shows the requirement is met. Checked row by row on
2026-12-19 (T-16): every path listed exists, except those marked **pending T-14**. Those need live runs with an
API key. `samples/mock-responses/sample-*.json` are hand-written fixtures (T-17): they show the output
shape and the validation/eval mechanics, not model quality.

### 6.1 Objective and Output

| Brief bullet | Covered by | Evidence |
|---|---|---|
| Candidate goal: working AI-powered solution for a common engineering challenge | FR-01–FR-09, NFR-01 | `README.md` (quick start), `docs/TESTING.md` (system check, mock eval); `samples/expected/` pending T-14; no screenshot (no browser available) |
| Processing meeting notes or requirement documents (text or PDF) | FR-01, FR-02 | `backend/src/main/java/com/smartbacklog/input/DocumentReader.java`, `DocumentReaderTest.java`, `samples/inputs/` (md, pdf, txt) |
| Analyzing existing backlog items (JSON file or simple integration) | FR-03, FR-08, FR-12 | `backend/src/main/java/com/smartbacklog/input/BacklogParser.java`, `BacklogParserTest.java`, `samples/backlogs/`, `backlogAnalysis` in `samples/mock-responses/sample-*.json` (hand-written); live `samples/expected/*.json` pending T-14 |
| Generating structured outputs like user stories or task lists | FR-04, FR-09, FR-20 | `backend/src/main/java/com/smartbacklog/model/BacklogResult.java`, `SchemaShapeTest.java`, `result.json` written by the CLI (T-13 system check); live `samples/expected/*.json` pending T-14 |
| Output: well-formatted user stories with clear descriptions | FR-04, FR-19 | `MarkdownRenderer.java` + golden file `backend/src/test/resources/render/expected-stories.md`, `frontend/src/components/StoryCard.tsx`; live `samples/expected/sample-N.md` pending T-14 |
| Output: basic acceptance criteria | FR-05 | `acceptanceCriteria` in `BacklogResult`/`Story`, `AC_COUNT` and `EMPTY_AC_FIELD` in `ResultValidatorTest.java`; live examples pending T-14 |
| Output: suggested priority or categorization | FR-06 | `priority`, `priorityRationale`, `category` in `model/Story.java`; `story_priority` / `must_share_max` rubric checks; live examples pending T-14 |
| Output: summary of key requirements identified | FR-07, FR-11 | `summary.keyRequirements` (schema order asserted by `SchemaShapeTest.java`), `validation/QuoteMatcher.java`, `ResultValidatorTest.java`; live examples pending T-14 |

### 6.2 Constraints

| Brief bullet | Covered by | Evidence |
|---|---|---|
| Use at least one AI API or framework | FR-09 | `backend/src/main/java/com/smartbacklog/ai/LiveBacklogAiClient.java`, `LiveBacklogAiClientTest.java` (WireMock); live `meta` in `samples/expected/*.json` pending T-14 |
| Include basic error handling | NFR-02, FR-02, FR-03 | `backend/src/main/java/com/smartbacklog/api/ApiExceptionHandler.java`, `model/ProblemType.java`, `AnalyzeControllerTest.java`, `ApiExceptionHandlerTest.java`, `CliRunnerTest.java`, SDD §5.3 |
| Demonstrate practical prompt engineering | FR-10, FR-11, FR-17 | `backend/src/main/resources/prompts/`, `docs/PROMPTS.md`, `PromptBuilderTest.java`; mock eval in `docs/TESTING.md`; live eval and experiments E1–E3 pending T-14/T-15 |
| Show how AI was used in your development process | Doc deliverable | `docs/AI_LOG.md` (research, spec, implementation, review sessions), `docs/research/` |

### 6.3 Required steps

| Step | Brief bullet | Covered by | Evidence |
|---|---|---|---|
| 1 | Clearly describe the problem you're solving | This file §1 | `docs/REQUIREMENTS.md` §1, `README.md` "Problem" |
| 1 | Identify 2-3 specific use cases | This file §2 | `docs/REQUIREMENTS.md` §2, `README.md` |
| 1 | Document AI tools used to refine the problem statement | Doc deliverable | `docs/AI_LOG.md` "Problem definition" |
| 2 | Architecture diagram: main components | SDD §3.1 | `docs/SDD.md` §3.1, `README.md` "Architecture" (same Mermaid) |
| 2 | Architecture diagram: how data flows | SDD §3.1 (numbered edges) | same |
| 2 | Architecture diagram: where AI is used | SDD §3.1 (red nodes) | same |
| 2 | Document your approach to prompt design | FR-10, SDD §8 | `docs/PROMPTS.md`, `docs/SDD.md` §8 |
| 2 | Include any AI assistance used in design phase | Doc deliverable | `docs/AI_LOG.md` "Design" |
| 3 | Create 2-3 sample inputs that represent realistic scenarios | FR-15 | `samples/inputs/`, `samples/backlogs/` |
| 3 | Define what "good output" looks like for each sample | FR-17 | `samples/rubrics/sample-{1,2,3}.json`, `docs/TESTING.md` |
| 3 | Manually verify your solution produces reasonable results | SDD §14.4 | `docs/TESTING.md` "End-to-end system check" (done, mock); manual review of live output and `samples/expected/` pending T-14 |
| 4 | Working code that demonstrates core functionality | FR-01–FR-16 | `backend/`, `frontend/`, `.github/workflows/ci.yml` (green), `docs/TESTING.md` |
| 4 | Clear README with setup instructions | NFR-01, NFR-11 | `README.md` (Docker, native, mock vs live, CLI, eval) |
| 4 | At least one AI integration | FR-09 | `LiveBacklogAiClient.java` |
| 4 | Basic logging or output that shows the process | NFR-03 | log lines (SDD §11.1; `AnalysisPipelineTest.java`), `run-log.txt` (`CliRunnerTest.java`), `meta.stages`, UI meta footer (`ResultView.tsx`) |
| 4 | Comments explaining key decisions | NFR-09 | source comments; `docs/research/00-decisions.md` |
| 5 | Brief summary of your approach | Doc deliverable | `README.md` (summary and "Approach" paragraph) |
| 5 | Examples of prompts used and why | FR-10 | `docs/PROMPTS.md` (full prompts, rationale table, iteration log) |
| 5 | Description of how you tested the solution | NFR-07, FR-17 | `docs/TESTING.md` |
| 5 | Reflection on what worked well and what you'd improve | Doc deliverable | `docs/REFLECTION.md` |

### 6.4 Evaluation criteria

| Criterion | Covered by | Evidence |
|---|---|---|
| Does the solution work and solve the stated problem? | FR-01–FR-21 | `docs/TESTING.md` (tests, mock eval, system check); `samples/expected/` and live eval pending T-14; no UI screenshot (no browser available) |
| Is the code readable and reasonably well-structured? | NFR-09, NFR-04 | SDD §3.3 package map, `scripts/loc.sh` output in README, tests |
| Are AI capabilities used effectively? | FR-09, FR-08, FR-18 | Structured outputs, stop-reason handling, cache and cost in `meta`, `docs/PROMPTS.md` |
| Is there evidence of thoughtful prompt engineering? | FR-10, FR-11, FR-17 | `docs/PROMPTS.md` (rationale, versioning; v0 vs v1 ablation and iterations pending T-15), injection and ambiguity traps in `samples/` |
| Can the solution be run and tested by reviewers? | NFR-01, FR-16, NFR-07, NFR-10 | `docker compose up`, mock mode, `--eval`, CI badge, `.env.example` |

### 6.5 Scope guidance and tips

| Brief bullet | Covered by | Evidence |
|---|---|---|
| Focus on demonstrating understanding, not production-ready systems | Out of scope §5, D-09 | `docs/REFLECTION.md` |
| A well-executed simple solution beats an incomplete complex one | One call, no persistence (D-09, D-13) | SDD §1.3 |
| Aim for 200-500 lines of code | NFR-04 | `README.md` LOC section |
| Completable in 8-12 hours of focused work | TASKS.md estimates | `docs/TASKS.md` (estimates), `docs/IMPLEMENTATION_PLAN.md` (execution summary) |
| Start simple and get something working first | TASKS.md milestone M1 (mock CLI end to end at T-07) | `docs/TASKS.md` |
| Document your AI usage throughout (prompts, tools, iterations) | Doc deliverable | `docs/AI_LOG.md`, `docs/PROMPTS.md` |
| Test with realistic examples | FR-15 | `samples/` |
| Ask for clarification if requirements are unclear | Spec concerns process | `docs/research/00-decisions.md` (user-approved decisions), `docs/AI_LOG.md` |
| Show your problem-solving process, not just the final result | Doc deliverables | `docs/research/`, `docs/IMPLEMENTATION_PLAN.md` (revision log), `docs/AI_LOG.md` ("Mistakes caught"), `docs/PROMPTS.md` iteration log (live rows pending T-14/T-15) |
