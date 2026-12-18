import { useEffect, useState, type ChangeEvent } from 'react'
import type { SampleInfo } from '../types.ts'

export type InputMode = 'upload' | 'paste' | 'sample'

const MAX_CHARS = 150_000
const TABS: { mode: InputMode; label: string }[] = [
  { mode: 'upload', label: 'Upload' },
  { mode: 'paste', label: 'Paste' },
  { mode: 'sample', label: 'Sample' },
]

interface Props {
  inputMode: InputMode
  onInputMode: (mode: InputMode) => void
  onDocumentFile: (file: File | null) => void
  text: string
  onText: (text: string) => void
  sampleId: string
  onSampleId: (id: string) => void
  onBacklogFile: (file: File | null) => void
  samples: SampleInfo[]
  canAnalyze: boolean
  loading: boolean
  live: boolean
  onAnalyze: () => void
}

const firstFile = (e: ChangeEvent<HTMLInputElement>) => e.target.files?.[0] ?? null

export function InputPanel(p: Props) {
  // Every panel stays mounted (just hidden) so switching tabs keeps the other tabs' values, file inputs included.
  return (
    <section className="panel" aria-label="Input">
      <div role="tablist" aria-label="Input source">
        {TABS.map(({ mode, label }) => (
          <button key={mode} type="button" role="tab" id={`tab-${mode}`} aria-controls={`panel-${mode}`}
            aria-selected={p.inputMode === mode} onClick={() => p.onInputMode(mode)}>
            {label}
          </button>
        ))}
      </div>
      <div role="tabpanel" id="panel-upload" aria-labelledby="tab-upload" hidden={p.inputMode !== 'upload'}>
        <label>
          Document (.md, .txt, .pdf)
          <input type="file" accept=".md,.markdown,.txt,.pdf" onChange={(e) => p.onDocumentFile(firstFile(e))} />
        </label>
      </div>
      <div role="tabpanel" id="panel-paste" aria-labelledby="tab-paste" hidden={p.inputMode !== 'paste'}>
        <label>
          Document text
          <textarea rows={10} value={p.text} onChange={(e) => p.onText(e.target.value)} />
        </label>
        <small className={p.text.length > MAX_CHARS ? 'over-limit' : undefined}>
          {p.text.length.toLocaleString('en-US')} / {MAX_CHARS.toLocaleString('en-US')} characters
        </small>
      </div>
      <div role="tabpanel" id="panel-sample" aria-labelledby="tab-sample" hidden={p.inputMode !== 'sample'}>
        <label>
          Sample
          <select value={p.sampleId} onChange={(e) => p.onSampleId(e.target.value)}>
            <option value="">Choose a sample</option>
            {p.samples.map((s) => (
              <option key={s.id} value={s.id}>{`${s.title} (use case ${s.useCase})`}</option>
            ))}
          </select>
        </label>
      </div>
      <label hidden={p.inputMode === 'sample'}>
        Backlog JSON (optional)
        <input type="file" accept=".json" onChange={(e) => p.onBacklogFile(firstFile(e))} />
      </label>
      <div className="actions">
        <button type="button" className="primary" disabled={!p.canAnalyze || p.loading} onClick={p.onAnalyze}>Analyze</button>
        {p.loading && <Elapsed live={p.live} />}
      </div>
    </section>
  )
}

// Mounted only while loading, so the counter restarts at zero for every run.
function Elapsed({ live }: { live: boolean }) {
  const [seconds, setSeconds] = useState(0)
  useEffect(() => {
    const timer = setInterval(() => setSeconds((s) => s + 1), 1000)
    return () => clearInterval(timer)
  }, [])
  return (
    <span role="status" className="loading">
      <span className="spinner" aria-hidden="true" />
      {live ? `Calling the model… ${seconds} s; typical 20–60 s` : `Analyzing… ${seconds} s`}
    </span>
  )
}
