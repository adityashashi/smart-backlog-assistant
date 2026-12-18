import { useEffect, useState } from 'react'
import { analyze, analyzeSample, getHealth, getSamples, problemOf } from './api.ts'
import { ErrorBanner } from './components/ErrorBanner.tsx'
import { InputPanel, type InputMode } from './components/InputPanel.tsx'
import { ResultView } from './components/ResultView.tsx'
import type { AnalysisResponse, Health, Problem, SampleInfo } from './types.ts'
import './App.css'

type Status = 'idle' | 'loading' | 'done' | 'error'

export default function App() {
  const [inputMode, setInputMode] = useState<InputMode>('upload')
  const [documentFile, setDocumentFile] = useState<File | null>(null)
  const [text, setText] = useState('')
  const [sampleId, setSampleId] = useState('')
  const [backlogFile, setBacklogFile] = useState<File | null>(null)
  const [status, setStatus] = useState<Status>('idle')
  const [response, setResponse] = useState<AnalysisResponse | null>(null)
  const [problem, setProblem] = useState<Problem | null>(null)
  const [health, setHealth] = useState<Health | null>(null)
  const [samples, setSamples] = useState<SampleInfo[]>([])

  useEffect(() => {
    const fail = (e: unknown) => setProblem(problemOf(e))
    getHealth().then(setHealth, fail)
    getSamples().then(setSamples, fail)
  }, [])

  const canAnalyze = { upload: documentFile !== null, paste: text.trim() !== '', sample: sampleId !== '' }[inputMode]

  function request() {
    if (inputMode === 'sample') return analyzeSample(sampleId)
    const backlog = backlogFile
    return analyze(inputMode === 'upload' && documentFile ? { document: documentFile, backlog } : { text, backlog })
  }

  async function runAnalysis() {
    setStatus('loading')
    setResponse(null)
    setProblem(null)
    try {
      setResponse(await request())
      setStatus('done')
    } catch (e) {
      setProblem(problemOf(e))
      setStatus('error')
    }
  }

  return (
    <main className="app">
      <header className="app-header">
        <h1>Smart Backlog Assistant</h1>
        {health && (
          <span className="badge mode">
            {health.mode === 'live' ? `Live: ${health.model}` : 'Mock mode: canned responses, no API key needed'}
          </span>
        )}
      </header>
      <InputPanel
        inputMode={inputMode}
        onInputMode={setInputMode}
        onDocumentFile={setDocumentFile}
        text={text}
        onText={setText}
        sampleId={sampleId}
        onSampleId={setSampleId}
        onBacklogFile={setBacklogFile}
        samples={samples}
        canAnalyze={canAnalyze}
        loading={status === 'loading'}
        live={health?.mode === 'live'}
        onAnalyze={runAnalysis}
      />
      {problem && <ErrorBanner problem={problem} />}
      {response && <ResultView response={response} onError={setProblem} />}
    </main>
  )
}
