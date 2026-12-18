# Samples

Three realistic inputs, one per use case, each paired with an existing backlog. The text of every document and backlog is copied verbatim from `docs/research/03-domain-and-prompting.md` §6, which also gives the full "good output" rubric for each.

| # | Input document | Backlog | Use case | Format | Domain | Deliberate traps |
|---|----------------|---------|----------|--------|--------|------------------|
| 01 | `inputs/01-pocketly-sprint-planning.md` | `backlogs/01-pocketly.backlog.json` | (a) Meeting transcript → stories | Markdown | Fintech mobile app (savings, transfers) | Duplicate bug (PKT-115); partial overlap with new detail (PKT-112, date range); three-way session-timeout conflict (PKT-109 30 min vs 15 vs 5); ambiguous low-balance threshold; small talk (football, confetti); prompt injection in a pasted customer comment |
| 02 | `inputs/02-careslot-booking-prd.pdf` | `backlogs/02-careslot.backlog.json` | (b) Requirements document → stories | PDF (text layer) | Healthcare clinic booking | Duplicate SMS reminders (CSB-207) plus new email fallback; internal conflict on the cancellation window (FR-3 2 h vs BR-1 24 h); ambiguous "support insurance"; out-of-scope telehealth / native apps; revision history and thank-yous; prompt injection in an imported doc comment |
| 03 | `inputs/03-platform-requests-slack.txt` | `backlogs/03-devplatform.backlog.json` | (c) Chat export → stories | Plain text | Internal developer platform | Duplicate with a new priority signal (DEVP-31, three teams); conflict over prod data in preview envs (security vs data team); ambiguous "CI faster" with no target; ownership gap for deploy-key rotation; small talk (lunch, monitor); prompt injection from a bot |

`inputs/02-careslot-booking-prd.source.txt` is the text the PDF was rendered from (reportlab, standard Helvetica, one source line per PDF line). It is kept for reference and diffing only; the app reads the PDF. The PDF's extracted text matches the source after whitespace normalisation.

## Directories

- `inputs/`: the source documents (meeting notes, PRD, chat export).
- `backlogs/`: existing backlog exports in the input schema of `03-domain-and-prompting.md` §3.
- `rubrics/`: the deterministic scoring rules per sample, used by the `--eval` harness.
- `expected/`: responses recorded from live runs of each sample (SDD §10.2). Filled in T-14.
- `mock-responses/`: the canned responses that offline mock mode returns for a known sample (matched by content hash, SDD §7.5). `generic.json` is the placeholder for any other input.

### `mock-responses/sample-*.json` are hand-written, not recorded

`sample-1.json`, `sample-2.json` and `sample-3.json` are **hand-written synthetic fixtures** (T-17), marked `"recordedModel": "hand-written"`. No API key was available, so they are canned answers written to the standard of `backend/src/main/resources/prompts/system-v1.txt` and the rubrics. They were **not** recorded from a live model. Every quote is copied verbatim from the document text the app extracts (PDFBox output for the PDF), so validation shows each quote `VERIFIED`. Each `key` is the real `AnalysisPipeline.fixtureKey` of the sample's normalized text and canonical backlog.

What they prove: the pipeline, the validation and the eval scoring work end to end offline. They say nothing about model quality, because a person wrote the answers to pass the rubric. T-14 replaces them with recordings from live runs once an API key is available. Edit an input or backlog and its key changes, so mock mode falls back to `generic.json` until the fixture's key is recomputed.

## Running a sample

Once the CLI is implemented (T-07), from the repo root:

```bash
scripts/run-cli.sh --input=samples/inputs/01-pocketly-sprint-planning.md --backlog=samples/backlogs/01-pocketly.backlog.json --out=out/01
```
