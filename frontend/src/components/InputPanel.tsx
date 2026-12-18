import { useEffect, useState, type ChangeEvent } from 'react'
import type { AnalyzeInput } from '../api.ts'
import type { SampleInfo } from '../types.ts'

type InputMode = 'upload' | 'paste' | 'sample'

const MAX_CHARS = 150_000
const TABS: { mode: InputMode; label: string }[] = [
  { mode: 'upload', label: 'Upload' },
  { mode: 'paste', label: 'Paste' },
  { mode: 'sample', label: 'Sample' },
]

interface Props {
  samples: SampleInfo[]
  loading: boolean
  live: boolean
  onAnalyze: (input: AnalyzeInput) => void
  onRunSample: (sampleId: string) => void
}

const firstFile = (e: ChangeEvent<HTMLInputElement>) => e.target.files?.[0] ?? null

export function InputPanel({ samples, loading, live, onAnalyze, onRunSample }: Props) {
  const [inputMode, setInputMode] = useState<InputMode>('upload')
  const [documentFile, setDocumentFile] = useState<File | null>(null)
  const [text, setText] = useState('')
  const [sampleId, setSampleId] = useState('')
  const [backlogFile, setBacklogFile] = useState<File | null>(null)

  const canAnalyze = { upload: documentFile !== null, paste: text.trim() !== '', sample: sampleId !== '' }[inputMode]

  function submit() {
    const backlog = backlogFile
    if (inputMode === 'sample') onRunSample(sampleId)
    else onAnalyze(inputMode === 'upload' && documentFile ? { document: documentFile, backlog } : { text, backlog })
  }

  // Every panel stays mounted (just hidden) so switching tabs keeps the other tabs' values, file inputs included.
  return (
    <section className="panel" aria-label="Input">
      <div role="tablist" aria-label="Input source">
        {TABS.map(({ mode, label }) => (
          <button key={mode} type="button" role="tab" id={`tab-${mode}`} aria-controls={`panel-${mode}`}
            aria-selected={inputMode === mode} onClick={() => setInputMode(mode)}>
            {label}
          </button>
        ))}
      </div>
      <div role="tabpanel" id="panel-upload" aria-labelledby="tab-upload" hidden={inputMode !== 'upload'}>
        <label>
          Document (.md, .txt, .pdf)
          <input type="file" accept=".md,.markdown,.txt,.pdf" onChange={(e) => setDocumentFile(firstFile(e))} />
        </label>
      </div>
      <div role="tabpanel" id="panel-paste" aria-labelledby="tab-paste" hidden={inputMode !== 'paste'}>
        <label>
          Document text
          <textarea rows={10} value={text} onChange={(e) => setText(e.target.value)} />
        </label>
        <small className={text.length > MAX_CHARS ? 'over-limit' : undefined}>
          {text.length.toLocaleString('en-US')} / {MAX_CHARS.toLocaleString('en-US')} characters
        </small>
      </div>
      <div role="tabpanel" id="panel-sample" aria-labelledby="tab-sample" hidden={inputMode !== 'sample'}>
        <label>
          Sample
          <select value={sampleId} onChange={(e) => setSampleId(e.target.value)}>
            <option value="">Choose a sample</option>
            {samples.map((s) => (
              <option key={s.id} value={s.id}>{`${s.title} (use case ${s.useCase})`}</option>
            ))}
          </select>
        </label>
      </div>
      <label hidden={inputMode === 'sample'}>
        Backlog JSON (optional)
        <input type="file" accept=".json" onChange={(e) => setBacklogFile(firstFile(e))} />
      </label>
      <div className="actions">
        <button type="button" className="primary" disabled={!canAnalyze || loading} onClick={submit}>Analyze</button>
        {loading && <Elapsed live={live} />}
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
