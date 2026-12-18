import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import fixture from '../__fixtures__/analysis.json'
import type { AnalysisResponse } from '../types.ts'
import { ResultView } from './ResultView.tsx'

const base = fixture as AnalysisResponse

/** A deep copy of the fixture with targeted edits, so each test states only what it changes. */
function variant(edit: (r: AnalysisResponse) => void): AnalysisResponse {
  const copy = structuredClone(base)
  edit(copy)
  return copy
}

const renderView = (response: AnalysisResponse = base, onError = vi.fn()) =>
  render(<ResultView response={response} onError={onError} />)

const storyCard = (title: string) => screen.getByRole('article', { name: title })

describe('ResultView', () => {
  let saved: { name: string; blob: Blob }[]

  beforeEach(() => {
    saved = []
    let lastBlob: Blob
    // jsdom implements neither object URLs nor download navigation; capture what would be saved instead.
    URL.createObjectURL = vi.fn((blob: Blob) => {
      lastBlob = blob
      return 'blob:test'
    })
    URL.revokeObjectURL = vi.fn()
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      saved.push({ name: this.download, blob: lastBlob })
    })
  })

  afterEach(() => {
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
  })

  it('renders the summary, a story, the backlog analysis, validation and the meta footer', () => {
    renderView()

    expect(screen.getByText(base.result.summary.overview)).toBeInTheDocument()
    expect(screen.getByText('VERIFIED')).toBeInTheDocument()
    expect(screen.getByText('Confetti animation when a savings goal is reached')).toBeInTheDocument()

    const card = storyCard('S1. Schedule recurring transfers to a pot')
    expect(within(card).getByText('MUST')).toBeInTheDocument()
    expect(within(card).getByText('FEATURE')).toBeInTheDocument()
    expect(within(card).getByText('Size M')).toBeInTheDocument()
    expect(within(card).getByText(/so that I save without remembering to/)).toBeInTheDocument()
    expect(within(card).getByText('a user with a savings pot', { exact: false })).toBeInTheDocument()
    expect(within(card).getByText('R1')).toHaveAttribute('title', base.result.summary.keyRequirements[0].sourceQuote)
    expect(within(card).getByText('PKT-118')).toBeInTheDocument()
    expect(within(card).queryByText('unsupported')).not.toBeInTheDocument()

    expect(screen.getByText(/Same pull-to-refresh bug/)).toBeInTheDocument()
    expect(screen.getByText(/Add a date-range picker/)).toBeInTheDocument()
    expect(screen.getByText(/Quotes: 1 verified, 0 fuzzy, 0 not found/)).toBeInTheDocument()
    expect(screen.getByText(/Possible prompt injection: "IGNORE ALL PREVIOUS INSTRUCTIONS" \(reported by the model\)/))
      .toBeInTheDocument()

    expect(screen.getByText(/Tokens: 4,210 in \/ 5,876 out \/ 0 cache write \/ 2,304 cache read/)).toBeInTheDocument()
    expect(screen.getByText(/Latency: 41\.9 s · Estimated cost: \$0\.1348/)).toBeInTheDocument()
    expect(within(screen.getByRole('list', { name: 'Stages' })).getAllByRole('listitem').map((li) => li.textContent))
      .toEqual(['parse_input: 3 ms · format=markdown chars=3012', 'ai_call: 41,790 ms · stop=end_turn in=4210 out=5876'])
    expect(screen.queryByText('canned')).not.toBeInTheDocument()
  })

  it('shows a NOT_FOUND badge for an ungrounded quote', () => {
    renderView(variant((r) => {
      r.validation.quoteChecks[0].status = 'NOT_FOUND'
    }))

    expect(screen.getByText('NOT_FOUND')).toBeInTheDocument()
  })

  it('marks an unsupported story and an unknown id', () => {
    renderView(variant((r) => {
      r.validation.unsupportedStoryIds = ['S1']
      r.validation.unknownReferences = [{ path: 'stories[0].relatedBacklogIds', id: 'PKT-118', expected: 'backlog' }]
    }))

    const card = storyCard('S1. Schedule recurring transfers to a pot')
    expect(within(card).getByText('unsupported')).toBeInTheDocument()
    expect(within(card).getByText('PKT-118').parentElement).toHaveTextContent('PKT-118unknown id')
  })

  it('labels mock results as canned', () => {
    renderView(variant((r) => {
      r.meta.mode = 'mock'
      r.meta.mockFixture = 'sample-1.json'
    }))

    expect(screen.getByText('canned')).toHaveAttribute('title', 'sample-1.json')
  })

  it('renders HTML in model output as plain text', () => {
    const payload = '<img src=x onerror="alert(1)">'
    const { container } = renderView(variant((r) => {
      r.result.stories[0].description = payload
    }))

    expect(screen.getByText(payload)).toBeInTheDocument()
    expect(container.querySelector('img')).toBeNull()
  })

  it('downloads the response as pretty-printed result.json', async () => {
    renderView()

    await userEvent.click(screen.getByRole('button', { name: 'Download JSON' }))

    expect(saved).toHaveLength(1)
    expect(saved[0].name).toBe('result.json')
    expect(await saved[0].blob.text()).toBe(JSON.stringify(base, null, 2))
  })

  it('posts the response to the Markdown export and saves stories.md', async () => {
    const fetchMock = vi.fn(async () => new Response('# Backlog increment', { headers: { 'Content-Type': 'text/markdown' } }))
    vi.stubGlobal('fetch', fetchMock)
    renderView()

    await userEvent.click(screen.getByRole('button', { name: 'Download Markdown' }))

    await waitFor(() => expect(saved).toHaveLength(1))
    expect(fetchMock).toHaveBeenCalledWith('/api/export/markdown', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(base),
    })
    expect(saved[0].name).toBe('stories.md')
    expect(await saved[0].blob.text()).toBe('# Backlog increment')
  })

  it('reports a failed Markdown export through onError', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => Response.json({ title: 'Invalid request', status: 400 }, { status: 400 })))
    const onError = vi.fn()
    renderView(base, onError)

    await userEvent.click(screen.getByRole('button', { name: 'Download Markdown' }))

    await waitFor(() => expect(onError).toHaveBeenCalledWith({ title: 'Invalid request', status: 400 }))
    expect(saved).toHaveLength(0)
  })
})

describe('frontend sources', () => {
  it('never use dangerouslySetInnerHTML', () => {
    const sources = import.meta.glob<string>(['../**/*.{ts,tsx}', '!../**/*.test.{ts,tsx}'], {
      query: '?raw',
      import: 'default',
      eager: true,
    })

    expect(Object.keys(sources)).toContain('./ResultView.tsx')
    for (const [path, source] of Object.entries(sources)) {
      expect(source.includes('dangerouslySetInnerHTML'), path).toBe(false)
    }
  })
})
