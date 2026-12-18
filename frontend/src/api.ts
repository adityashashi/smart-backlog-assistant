import type { AnalysisResponse, Health, Problem, SampleInfo } from './types.ts'

export class ApiError extends Error {
  readonly problem: Problem

  constructor(problem: Problem) {
    super(problem.title)
    this.problem = problem
  }
}

export type AnalyzeInput = ({ document: File } | { text: string }) & { backlog?: File | null }

const NETWORK_ERROR: Problem = { title: 'Network error', detail: 'Could not reach the server.' }

export function problemOf(error: unknown): Problem {
  if (error instanceof ApiError) return error.problem
  return { title: 'Unexpected error', detail: error instanceof Error ? error.message : String(error) }
}

async function readProblem(res: Response): Promise<Problem> {
  try {
    const body: unknown = await res.json()
    if (typeof body === 'object' && body !== null && typeof (body as Problem).title === 'string') return body as Problem
  } catch {
    // Not JSON (e.g. a proxy's HTML error page): fall through to the status-only problem.
  }
  return { title: `HTTP ${res.status}`, status: res.status }
}

async function send(url: string, init?: RequestInit): Promise<Response> {
  let res: Response
  try {
    res = await fetch(url, init)
  } catch {
    throw new ApiError(NETWORK_ERROR)
  }
  if (!res.ok) throw new ApiError(await readProblem(res))
  return res
}

const getJson = async <T>(url: string, init?: RequestInit) => (await send(url, init)).json() as Promise<T>

export const getHealth = () => getJson<Health>('/api/health')

export const getSamples = () => getJson<SampleInfo[]>('/api/samples')

export function analyze(input: AnalyzeInput): Promise<AnalysisResponse> {
  const form = new FormData()
  if ('document' in input) form.append('document', input.document)
  else form.append('text', input.text)
  if (input.backlog) form.append('backlog', input.backlog)
  // No Content-Type header: the browser must add the multipart boundary itself.
  return getJson('/api/analyze', { method: 'POST', body: form })
}

export const analyzeSample = (id: string) =>
  getJson<AnalysisResponse>(`/api/samples/${encodeURIComponent(id)}/analyze`, { method: 'POST' })

export async function exportMarkdown(response: AnalysisResponse): Promise<Blob> {
  const res = await send('/api/export/markdown', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(response),
  })
  return res.blob()
}
