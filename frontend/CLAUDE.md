# frontend: React 19 + TypeScript 7 + Vite 8 (npm)

One page that uploads, pastes or picks a sample, calls the API and renders the result. Spec: SDD §12 (screens,
state, API client, files), §4.2–§4.3 (the JSON it renders), §5.1 and §5.3 (endpoints and ProblemDetail errors).
Path rule: `.claude/rules/frontend.md`.

Scripts (run here): `npm run lint` (oxlint), `npm run typecheck` (`tsc -b`), `npm test -- --run`, `npm run build`,
`npm run dev` (proxies `/api` to `:8080`; start the backend with `scripts/mvn.sh spring-boot:run`).

## Shape

- Files are exactly SDD §12.4: `src/types.ts`, `src/api.ts`, `src/App.tsx`, `src/App.css`,
  `src/components/{InputPanel,ResultView,StoryCard,ErrorBanner}.tsx`, `src/__fixtures__/analysis.json`.
  UI component code counts toward the ~200-line core budget (SDD §16), so keep components plain.
- State is `useState` hooks matching SDD §12.2: request state in `App.tsx`, form state in `InputPanel.tsx`.
  Other components receive props and callbacks.
  The SDD rules out a router, a state library, a UI kit and a Markdown renderer; plain CSS in `App.css`.
- `types.ts` types the backend fields the UI reads (camelCase, enums as string-literal unions), not every field.
  When a backend record renames or retypes one of those fields, this file changes in the same task.

## API calls (`src/api.ts`)

- Same-origin relative URLs (`/api/...`) with `fetch`. `analyze` sends `FormData` and leaves `Content-Type`
  unset so the browser adds the boundary.
- A non-OK response throws `ApiError` holding a `Problem` parsed from the RFC 9457 body; a non-JSON body becomes
  `{ title: 'HTTP <status>' }`; a network failure becomes "Network error" (SDD §12.1).

## Rendering model output

Model output is shaped by third-party documents. Render every string as React text (auto-escaped);
`dangerouslySetInnerHTML` is banned. Status badges pair colour with a text label (VERIFIED / FUZZY / NOT_FOUND,
"unsupported").

## TypeScript and lint

- Type props explicitly; use `unknown` and narrow at the API boundary where `any` would be tempting.
- oxlint (`.oxlintrc.json`: react, typescript, oxc plugins) is the only linter; ESLint does not support TS 7.
  The post-edit hook runs it on every edited `.ts`/`.tsx` file.

## Tests

Vitest 5 + React Testing Library + jsdom, next to the code (`*.test.ts(x)`), setup in `src/setupTests.ts`
(jest-dom matchers). Stub `fetch` with `vi.stubGlobal`, render from `src/__fixtures__/analysis.json`, and query by
role, label or text. Use fake timers for the elapsed-seconds counter. No test touches the network.
