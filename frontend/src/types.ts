// The fields of the backend records (SDD §4.2–§4.3, §5.1) that the UI reads; the JSON carries more.

type Priority = 'MUST' | 'SHOULD' | 'COULD' | 'WONT'
type Category = 'FEATURE' | 'BUG' | 'TECH_DEBT' | 'UX' | 'SECURITY' | 'PERFORMANCE' | 'INFRA' | 'DOCS'
type Mode = 'live' | 'mock'

export interface AnalysisResponse {
  result: BacklogResult
  validation: ValidationReport
  meta: RunMeta
}

export interface BacklogResult {
  summary: {
    overview: string
    keyRequirements: { id: string; statement: string; sourceQuote: string; kind: 'FUNCTIONAL' | 'NON_FUNCTIONAL' | 'CONSTRAINT' }[]
    outOfScope: string[]
  }
  stories: Story[]
  backlogAnalysis: {
    duplicates: { requirementId: string; backlogId: string; explanation: string }[]
    conflicts: { description: string; requirementIds: string[]; backlogIds: string[] }[]
    gaps: { description: string; relatedIds: string[] }[]
    itemsToUpdate: { backlogId: string; suggestedChange: string; reason: string }[]
  }
  openQuestions: { id: string; question: string; sourceQuote: string; storyIds: string[] }[]
  assumptions: { statement: string; storyIds: string[] }[]
}

export interface Story {
  id: string
  title: string
  role: string
  goal: string
  benefit: string
  description: string
  acceptanceCriteria: { given: string; when: string; then: string }[]
  priority: Priority
  priorityRationale: string
  category: Category
  estimate: 'XS' | 'S' | 'M' | 'L' | 'XL'
  sourceRefs: string[]
  relatedBacklogIds: string[]
}

export interface ValidationReport {
  status: 'PASS' | 'WARN'
  quotes: { verified: number; fuzzy: number; notFound: number }
  quoteChecks: QuoteCheck[]
  unsupportedStoryIds: string[]
  unknownReferences: { id: string }[]
  injection: { suspected: boolean; phrases: string[]; reportedByModel: boolean }
  warnings: { code: string; path: string; message: string }[]
}

export interface QuoteCheck {
  path: string
  status: 'VERIFIED' | 'FUZZY' | 'NOT_FOUND'
  score: number
}

export interface RunMeta {
  mode: Mode
  model: string
  fallbackUsed: boolean
  promptVersion: string
  effort: string
  usage: { inputTokens: number; outputTokens: number; cacheCreationInputTokens: number; cacheReadInputTokens: number }
  estimatedCostUsd: number
  latencyMs: number
  mockFixture: string | null
  stages: { stage: string; ms: number; detail: string }[]
}

/** RFC 9457 body (SDD §5.3). Only `title` is guaranteed: a non-JSON error body yields just that and `status`. */
export interface Problem {
  title: string
  status?: number
  detail?: string
  requestId?: string
  retryable?: boolean
}

export interface Health {
  mode: Mode
  model: string
}

export interface SampleInfo {
  id: string
  title: string
  useCase: string
}
