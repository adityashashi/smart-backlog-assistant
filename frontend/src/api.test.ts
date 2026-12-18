import { afterEach, describe, expect, it, vi } from 'vitest'
import { analyze, analyzeSample, ApiError, getSamples } from './api.ts'

const stubFetch = (impl: () => Promise<Response>) => {
  const fetchMock = vi.fn(impl)
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

const caught = (promise: Promise<unknown>) =>
  promise.then(
    () => expect.fail('expected the call to reject'),
    (e: unknown) => {
      expect(e).toBeInstanceOf(ApiError)
      return (e as ApiError).problem
    },
  )

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('api', () => {
  it('turns a 413 ProblemDetail into an ApiError with title, detail and requestId', async () => {
    const body = {
      type: 'urn:smart-backlog:problem:input-too-large',
      title: 'Input too large',
      status: 413,
      detail: 'Document has 160,000 characters; the limit is 150,000.',
      instance: '/api/analyze',
      requestId: 'req-1',
      retryable: false,
    }
    stubFetch(async () => Response.json(body, { status: 413 }))

    const problem = await caught(analyze({ text: 'x' }))

    expect(problem).toMatchObject({ title: 'Input too large', detail: body.detail, requestId: 'req-1' })
  })

  it('turns a non-JSON 502 into a status-only problem', async () => {
    stubFetch(async () => new Response('<html>Bad gateway</html>', { status: 502 }))

    expect(await caught(getSamples())).toEqual({ title: 'HTTP 502', status: 502 })
  })

  it('reports a network failure as "Network error"', async () => {
    stubFetch(() => Promise.reject(new TypeError('Failed to fetch')))

    expect(await caught(getSamples())).toEqual({ title: 'Network error', detail: 'Could not reach the server.' })
  })

  it('sends FormData without a Content-Type header', async () => {
    const fetchMock = stubFetch(async () => Response.json({}))
    const document = new File(['# Notes'], 'notes.md')
    const backlog = new File(['[]'], 'backlog.json')

    await analyze({ document, backlog })

    const [url, init] = fetchMock.mock.calls[0] as unknown as [string, RequestInit]
    expect(url).toBe('/api/analyze')
    expect(init.method).toBe('POST')
    expect(init.headers).toBeUndefined()
    const form = init.body as FormData
    expect(form).toBeInstanceOf(FormData)
    expect((form.get('document') as File).name).toBe('notes.md')
    expect((form.get('backlog') as File).name).toBe('backlog.json')
    expect(form.has('text')).toBe(false)
  })

  it('posts pasted text as the text field and omits a missing backlog', async () => {
    const fetchMock = stubFetch(async () => Response.json({}))

    await analyze({ text: 'Users want CSV export.' })

    const form = (fetchMock.mock.calls[0] as unknown as [string, RequestInit])[1].body as FormData
    expect(form.get('text')).toBe('Users want CSV export.')
    expect(form.has('document')).toBe(false)
    expect(form.has('backlog')).toBe(false)
  })

  it('analyzes a sample by id with an empty POST', async () => {
    const fetchMock = stubFetch(async () => Response.json({}))

    await analyzeSample('sample-1')

    expect(fetchMock).toHaveBeenCalledWith('/api/samples/sample-1/analyze', { method: 'POST' })
  })
})
