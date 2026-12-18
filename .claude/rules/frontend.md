---
paths:
  - "frontend/src/**"
---

# Frontend source

Conventions live in `frontend/CLAUDE.md`; these are the checks to run on every edit under `frontend/src`.

- **Spec shapes.** Screens and behaviour: SDD §12.1. State: the `AppState` fields of SDD §12.2, as `useState`
  hooks in `App.tsx`. Files: SDD §12.4. Types: `types.ts` types only the SDD §4.2–§4.3 fields the UI reads (the JSON carries more); add a field when a component starts reading it.
- **Model output is untrusted text.** Render it as React children; `dangerouslySetInnerHTML` stays out of the
  codebase (T-12 tests for it). Links or HTML in model strings show as plain text.
- **Errors.** Every failed call surfaces as `ErrorBanner` with the ProblemDetail `title`, `detail`, `requestId`
  and the retry hint when `retryable`; a network failure shows "Network error".
- **Budget.** `components/`, `App.tsx` and `api.ts` share a ~200-line core budget (SDD §16). Prefer one plain
  component over a hierarchy of tiny ones; no new dependencies without a task asking for them.
- **Checks.** The post-edit hook runs oxlint on each edited file; the stop hook runs `npm run typecheck`. Before
  done: `npm run lint`, `npm run typecheck`, `npm test -- --run`, `npm run build` (the `verify` skill).
