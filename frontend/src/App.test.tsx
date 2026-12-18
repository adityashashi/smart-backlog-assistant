import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import fixture from './__fixtures__/analysis.json'
import App from './App.tsx'
import type { Health, SampleInfo } from './types.ts'

const mockHealth: Health = { mode: 'mock', model: 'test-model' }
const samples: SampleInfo[] = [{ id: 'sample-1', title: 'Pocketly sprint-planning transcript', useCase: 'a' }]

/** Stubs fetch: GET health and samples succeed; every POST is answered by `post`. */
function stubApi(post: () => Promise<Response>, health: Health = mockHealth) {
  const fetchMock = vi.fn((url: string, init?: RequestInit) => {
    if (init?.method === 'POST') return post()
    return Promise.resolve(Response.json(url === '/api/health' ? health : samples))
  })
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

const pending = () => new Promise<Response>(() => {})

afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

describe('App', () => {
  it('shows the mock-mode badge and lists the samples', async () => {
    stubApi(pending)
    const user = userEvent.setup()
    render(<App />)

    expect(await screen.findByText('Mock mode: canned responses, no API key needed')).toBeInTheDocument()
    await user.click(screen.getByRole('tab', { name: 'Sample' }))
    expect(await screen.findByRole('option', { name: 'Pocketly sprint-planning transcript (use case a)' })).toBeInTheDocument()
  })

  it('shows the live model in the badge', async () => {
    stubApi(pending, { ...mockHealth, mode: 'live' })
    render(<App />)

    expect(await screen.findByText('Live: test-model')).toBeInTheDocument()
  })

  it('disables Analyze until there is input, and while loading shows elapsed seconds', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    const fetchMock = stubApi(pending)
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    render(<App />)
    const analyzeButton = screen.getByRole('button', { name: 'Analyze' })
    expect(analyzeButton).toBeDisabled()

    await user.click(screen.getByRole('tab', { name: 'Paste' }))
    await user.type(screen.getByLabelText('Document text'), 'Users want CSV export.')
    expect(screen.getByText('22 / 150,000 characters')).toBeInTheDocument()
    expect(analyzeButton).toBeEnabled()

    await user.click(analyzeButton)
    expect(analyzeButton).toBeDisabled()
    expect(fetchMock).toHaveBeenCalledWith('/api/analyze', expect.objectContaining({ method: 'POST' }))
    act(() => vi.advanceTimersByTime(3000))
    expect(screen.getByRole('status')).toHaveTextContent('Analyzing… 3 s')
  })

  it('keeps each tab\'s value when switching tabs', async () => {
    stubApi(pending)
    const user = userEvent.setup()
    render(<App />)

    await user.click(screen.getByRole('tab', { name: 'Paste' }))
    await user.type(screen.getByLabelText('Document text'), 'Notes')
    await user.click(screen.getByRole('tab', { name: 'Sample' }))
    expect(screen.getByRole('button', { name: 'Analyze' })).toBeDisabled()
    await user.click(screen.getByRole('tab', { name: 'Paste' }))

    expect(screen.getByLabelText('Document text')).toHaveValue('Notes')
    expect(screen.getByRole('button', { name: 'Analyze' })).toBeEnabled()
  })

  it('shows a ProblemDetail error with request id and the retry hint when retryable', async () => {
    const problem = {
      type: 'urn:smart-backlog:problem:ai-unavailable',
      title: 'AI service unavailable',
      status: 503,
      detail: 'The AI service did not respond. Try again in a minute.',
      instance: '/api/samples/sample-1/analyze',
      requestId: 'req-42',
      retryable: true,
    }
    stubApi(async () => Response.json(problem, { status: 503 }))
    const user = userEvent.setup()
    render(<App />)

    await user.click(screen.getByRole('tab', { name: 'Sample' }))
    await screen.findByRole('option', { name: /Pocketly/ })
    await user.selectOptions(screen.getByRole('combobox'), 'sample-1')
    await user.click(screen.getByRole('button', { name: 'Analyze' }))

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('AI service unavailable')
    expect(alert).toHaveTextContent(problem.detail)
    expect(alert).toHaveTextContent('Request id: req-42')
    expect(alert).toHaveTextContent('You can retry.')
  })

  it('renders the results of a successful analysis', async () => {
    stubApi(async () => Response.json(fixture))
    const user = userEvent.setup()
    render(<App />)

    await user.click(screen.getByRole('tab', { name: 'Paste' }))
    await user.type(screen.getByLabelText('Document text'), 'Notes')
    await user.click(screen.getByRole('button', { name: 'Analyze' }))

    expect(await screen.findByRole('article', { name: 'S1. Schedule recurring transfers to a pot' })).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('uploads the document and backlog files', async () => {
    const fetchMock = stubApi(pending)
    const user = userEvent.setup()
    render(<App />)

    await user.upload(screen.getByLabelText('Document (.md, .txt, .pdf)'), new File(['# Notes'], 'notes.md'))
    await user.upload(screen.getByLabelText('Backlog JSON (optional)'), new File(['[]'], 'backlog.json'))
    await user.click(screen.getByRole('button', { name: 'Analyze' }))

    const form = fetchMock.mock.calls.find(([url]) => url === '/api/analyze')?.[1]?.body as FormData
    expect((form.get('document') as File).name).toBe('notes.md')
    expect((form.get('backlog') as File).name).toBe('backlog.json')
  })

  it('omits the retry hint for a non-retryable error', async () => {
    stubApi(async () => Response.json({ title: 'Empty document', status: 422, retryable: false }, { status: 422 }))
    const user = userEvent.setup()
    render(<App />)

    await user.click(screen.getByRole('tab', { name: 'Paste' }))
    await user.type(screen.getByLabelText('Document text'), ' x')
    await user.click(screen.getByRole('button', { name: 'Analyze' }))

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('Empty document')
    expect(alert).not.toHaveTextContent('You can retry.')
  })

  it('shows "Network error" when the server cannot be reached', async () => {
    vi.stubGlobal('fetch', vi.fn(() => Promise.reject(new TypeError('Failed to fetch'))))
    render(<App />)

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('Network error')
    expect(alert).toHaveTextContent('Could not reach the server.')
  })
})
