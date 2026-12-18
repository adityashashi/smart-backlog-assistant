import type { Problem } from '../types.ts'

export function ErrorBanner({ problem }: { problem: Problem }) {
  return (
    <div className="error-banner" role="alert">
      <strong>{problem.title}</strong>
      {problem.detail && <p>{problem.detail}</p>}
      {problem.retryable && <p>You can retry.</p>}
      {problem.requestId && <small>Request id: {problem.requestId}</small>}
    </div>
  )
}
