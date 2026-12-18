import { useEffect, useState } from 'react'
import { analyze, analyzeSample, getHealth, getSamples, problemOf } from './api.ts'
import { ErrorBanner } from './components/ErrorBanner.tsx'
import { InputPanel } from './components/InputPanel.tsx'
import { ResultView } from './components/ResultView.tsx'
import type { AnalysisResponse, Health, Problem, SampleInfo } from './types.ts'
import './App.css'

type Status = 'idle' | 'loading' | 'done' | 'error'

export default function App() {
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

  async function run(request: Promise<AnalysisResponse>) {
    setStatus('loading')
    setResponse(null)
    setProblem(null)
    try {
      setResponse(await request)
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
      <InputPanel samples={samples} loading={status === 'loading'} live={health?.mode === 'live'}
        onAnalyze={(input) => run(analyze(input))} onRunSample={(id) => run(analyzeSample(id))} />
      {problem && <ErrorBanner problem={problem} />}
      {response && <ResultView response={response} onError={setProblem} />}
    </main>
  )
}
