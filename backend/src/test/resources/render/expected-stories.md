# Backlog increment: lumen-export-notes.md

Mode: live · Model: test-model · Prompt: v1 · Generated: 2026-12-19T10:12:03Z
Validation: WARN · Quotes: 1 verified, 0 fuzzy, 1 not found

## Summary

The sprint adds a CSV export of the reading list with a ten-second performance target.

| ID | Requirement | Kind | Source quote | Quote check |
|---|---|---|---|---|
| R1 | Users can export their reading list as CSV from the settings page. | FUNCTIONAL | "Users must be able to export their reading list as a CSV file from the settings page" | VERIFIED |
| R2 | Exports of 5,000 books finish in 10 s \| p95. | NON_FUNCTIONAL | "Exports always finish in under three seconds" | NOT_FOUND |

**Out of scope**
- PDF export

## User stories

### S1. Export the reading list as CSV

As a **reader**, I want **to export my reading list as a CSV file**, so that **I can use my list in other tools**.

The export is started from the settings page.

- Priority: **MUST**: Customers keep asking for it.
- Category: FEATURE · Estimate: M · Sources: R1 · Related backlog: LUM-3

Acceptance criteria:
1. **Given** a reader with books in their list, **when** they choose Export on the settings page, **then** a CSV file with one row per book downloads.
2. **Given** a reader with an empty list, **when** they choose Export, **then** a CSV file with only the header row downloads.

### S2. Keep large exports under ten seconds

**Warning: unsupported by verified quotes.**

As a **reader with a large library**, I want **my export to finish quickly**, so that **I do not give up waiting**.

Lists of up to five thousand books must export within ten seconds.

- Priority: **SHOULD**: The notes state a time limit but no release date.
- Category: PERFORMANCE · Estimate: S · Sources: R2 · Related backlog: none

Acceptance criteria:
1. **Given** a list of 5,000 books, **when** the reader exports it, **then** the file is ready within 10 s.
2. **Given** an export in progress, **when** it is still running after 10 s, **then** the run is logged as slow.

## Backlog analysis

**Duplicates**
_None._

**Conflicts**
_None._

**Gaps**
- Nobody owns the \<b\>CSV\</b\> layout; see [notes](javascript :alert(1)) & R\&amp;D. (related: R1, S9 (unknown id))

**Suggested updates to existing items**
- LUM-3: Add an Export button to the settings page. (R1 places the export there.)

## Open questions
- **Q1** Should the export include archived books? (stories: S1) Quote: "Should the export include archived books?"

## Assumptions
- CSV columns follow the reading-list view. (stories: S1)

## Validation warnings
- QUOTE_NOT_FOUND at summary.keyRequirements[1].sourceQuote: R2: quote not in source.
- UNSUPPORTED_STORY at stories[1]: S2 cites no verified requirement.
- UNKNOWN_REFERENCE at backlogAnalysis.gaps[0].relatedIds: Unknown id S9 (expected any).

## Run
Tokens: 4,210 in / 5,876 out / 2,304 cache read · Estimated cost: $0.1348 · Latency: 41.9 s
