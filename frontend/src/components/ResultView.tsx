import type { ReactNode } from 'react'
import { exportMarkdown, problemOf } from '../api.ts'
import type { AnalysisResponse, Problem, QuoteCheck } from '../types.ts'
import { Ids, StoryCard } from './StoryCard.tsx'

interface Props {
  response: AnalysisResponse
  onError: (problem: Problem) => void
}

const num = (n: number) => n.toLocaleString('en-US')

function saveBlob(blob: Blob, fileName: string) {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName
  link.click()
  // Revoke on the next tick: some browsers start reading the blob only after click() returns.
  setTimeout(() => URL.revokeObjectURL(url))
}

function List<T>({ items, render }: { items: T[]; render: (item: T, index: number) => ReactNode }) {
  if (items.length === 0) return <p className="muted">None.</p>
  return <ul>{items.map((item, i) => <li key={i}>{render(item, i)}</li>)}</ul>
}

function Quote({ text, check }: { text: string; check?: QuoteCheck }) {
  return (
    <blockquote>
      {`“${text}” `}
      {check && <span className={`badge ${check.status}`} title={`Match score ${check.score}`}>{check.status}</span>}
    </blockquote>
  )
}

export function ResultView({ response, onError }: Props) {
  const { result, validation: v, meta } = response
  const { usage } = meta
  const { duplicates, conflicts, gaps, itemsToUpdate } = result.backlogAnalysis
  const checks = new Map(v.quoteChecks.map((c) => [c.path, c]))
  const unknown = new Set(v.unknownReferences.map((u) => u.id))
  const quotes = new Map(result.summary.keyRequirements.map((r) => [r.id, r.sourceQuote]))
  const ids = (list: string[]) => <Ids ids={list} unknown={unknown} />

  const downloadJson = () =>
    saveBlob(new Blob([JSON.stringify(response, null, 2)], { type: 'application/json' }), 'result.json')
  const downloadMarkdown = () =>
    exportMarkdown(response).then((blob) => saveBlob(blob, 'stories.md'), (e: unknown) => onError(problemOf(e)))

  return (
    <section className="results" aria-label="Results">
      <div className="actions">
        <button type="button" onClick={downloadJson}>Download JSON</button>
        <button type="button" onClick={downloadMarkdown}>Download Markdown</button>
      </div>

      <h2>Summary</h2>
      <p>{result.summary.overview}</p>
      <h3>Key requirements</h3>
      <List items={result.summary.keyRequirements} render={(r, i) => (
        <><code>{r.id}</code> {r.statement} <span className="muted">({r.kind})</span>
          <Quote text={r.sourceQuote} check={checks.get(`summary.keyRequirements[${i}].sourceQuote`)} /></>
      )} />
      <h3>Out of scope</h3>
      <List items={result.summary.outOfScope} render={(item) => item} />

      <h2>Stories</h2>
      {result.stories.map((s, i) => (
        <StoryCard key={`${s.id}-${i}`} story={s} unsupported={v.unsupportedStoryIds.includes(s.id)}
          unknown={unknown} quotes={quotes} />
      ))}

      <h2>Backlog analysis</h2>
      <h3>Duplicates</h3>
      <List items={duplicates} render={(d) => <>{ids([d.requirementId])} duplicates {ids([d.backlogId])}: {d.explanation}</>} />
      <h3>Conflicts</h3>
      <List items={conflicts} render={(c) => <>{c.description} {ids([...c.requirementIds, ...c.backlogIds])}</>} />
      <h3>Gaps</h3>
      <List items={gaps} render={(g) => <>{g.description} {ids(g.relatedIds)}</>} />
      <h3>Suggested updates</h3>
      <List items={itemsToUpdate} render={(u) => <>{ids([u.backlogId])}: {u.suggestedChange} <span className="muted">({u.reason})</span></>} />

      <h2>Open questions</h2>
      <List items={result.openQuestions} render={(q, i) => (
        <><code>{q.id}</code> {q.question} {ids(q.storyIds)}
          {q.sourceQuote && <Quote text={q.sourceQuote} check={checks.get(`openQuestions[${i}].sourceQuote`)} />}</>
      )} />
      <h2>Assumptions</h2>
      <List items={result.assumptions} render={(a) => <>{a.statement} {ids(a.storyIds)}</>} />

      <h2>Validation</h2>
      <p>
        <span className={`badge ${v.status}`}>{v.status}</span>{' '}
        {`Quotes: ${v.quotes.verified} verified, ${v.quotes.fuzzy} fuzzy, ${v.quotes.notFound} not found`}
      </p>
      <p>
        {v.injection.suspected
          ? `Possible prompt injection: "${v.injection.phrases.join('", "')}" (${v.injection.reportedByModel ? 'reported' : 'not reported'} by the model)`
          : 'No prompt injection detected.'}
      </p>
      <List items={v.warnings} render={(w) => <><code>{w.code}</code> {w.path}: {w.message}</>} />

      <footer className="meta">
        <p>
          {`Mode: ${meta.mode} `}
          {meta.mode === 'mock' && <span className="badge" title={meta.mockFixture ?? undefined}>canned</span>}
          {` · Model: ${meta.model} · Fallback: ${meta.fallbackUsed ? 'yes' : 'no'} · Prompt: ${meta.promptVersion} · Effort: ${meta.effort}`}
        </p>
        <p>
          {`Tokens: ${num(usage.inputTokens)} in / ${num(usage.outputTokens)} out / `}
          {`${num(usage.cacheCreationInputTokens)} cache write / ${num(usage.cacheReadInputTokens)} cache read`}
          {` · Latency: ${(meta.latencyMs / 1000).toFixed(1)} s · Estimated cost: $${meta.estimatedCostUsd.toFixed(4)}`}
        </p>
        <p id="stages-label">Stages</p>
        <ol aria-labelledby="stages-label">
          {meta.stages.map((s) => <li key={s.stage}>{`${s.stage}: ${num(s.ms)} ms · ${s.detail}`}</li>)}
        </ol>
      </footer>
    </section>
  )
}
