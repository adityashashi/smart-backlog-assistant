// Mirrors of the backend records (SDD §4.2–§4.3), field for field.

export type Priority = 'MUST' | 'SHOULD' | 'COULD' | 'WONT'
export type Category = 'FEATURE' | 'BUG' | 'TECH_DEBT' | 'UX' | 'SECURITY' | 'PERFORMANCE' | 'INFRA' | 'DOCS'
export type RequirementKind = 'FUNCTIONAL' | 'NON_FUNCTIONAL' | 'CONSTRAINT'
export type Estimate = 'XS' | 'S' | 'M' | 'L' | 'XL'
export type QuoteStatus = 'VERIFIED' | 'FUZZY' | 'NOT_FOUND'

export interface BacklogResult {
  summary: Summary
  stories: Story[]
  backlogAnalysis: BacklogAnalysis
  openQuestions: OpenQuestion[]
  assumptions: Assumption[]
}

export interface Summary {
  overview: string
  keyRequirements: KeyRequirement[]
  outOfScope: string[]
}

export interface KeyRequirement {
  id: string
  statement: string
  sourceQuote: string
  kind: RequirementKind
}

export interface Story {
  id: string
  title: string
  role: string
  goal: string
  benefit: string
  description: string
  acceptanceCriteria: AcceptanceCriterion[]
  priority: Priority
  priorityRationale: string
  category: Category
  estimate: Estimate
  sourceRefs: string[]
  relatedBacklogIds: string[]
}

export interface AcceptanceCriterion {
  given: string
  when: string
  then: string
}

export interface BacklogAnalysis {
  duplicates: Duplicate[]
  conflicts: Conflict[]
  gaps: Gap[]
  itemsToUpdate: ItemUpdate[]
}

export interface Duplicate {
  requirementId: string
  backlogId: string
  explanation: string
}

export interface Conflict {
  description: string
  requirementIds: string[]
  backlogIds: string[]
}

export interface Gap {
  description: string
  relatedIds: string[]
}

export interface ItemUpdate {
  backlogId: string
  suggestedChange: string
  reason: string
}

export interface OpenQuestion {
  id: string
  question: string
  sourceQuote: string
  storyIds: string[]
}

export interface Assumption {
  statement: string
  storyIds: string[]
}

export interface AnalysisResponse {
  result: BacklogResult
  validation: ValidationReport
  meta: RunMeta
}

export interface RunMeta {
  requestId: string
  mode: 'live' | 'mock'
  model: string
  fallbackUsed: boolean
  promptVersion: string
  effort: string
  stopReason: string
  usage: TokenUsage
  estimatedCostUsd: number
  latencyMs: number
  aiLatencyMs: number
  mockFixture: string | null
  input: InputInfo
  stages: StageTiming[]
  generatedAt: string
}

export interface TokenUsage {
  inputTokens: number
  outputTokens: number
  cacheCreationInputTokens: number
  cacheReadInputTokens: number
}

export interface InputInfo {
  documentName: string
  format: string
  chars: number
  pages: number | null
  backlogItems: number
  documentSha256: string
}

export interface StageTiming {
  stage: string
  ms: number
  detail: string
}

export interface ValidationReport {
  status: 'PASS' | 'WARN'
  quotes: QuoteSummary
  quoteChecks: QuoteCheck[]
  unsupportedStoryIds: string[]
  unknownReferences: UnknownReference[]
  injection: InjectionCheck
  warnings: ValidationWarning[]
}

export interface QuoteSummary {
  verified: number
  fuzzy: number
  notFound: number
}

export interface QuoteCheck {
  ref: string
  path: string
  status: QuoteStatus
  score: number
}

export interface UnknownReference {
  path: string
  id: string
  expected: 'backlog' | 'requirement' | 'story' | 'any'
}

export interface InjectionCheck {
  suspected: boolean
  phrases: string[]
  reportedByModel: boolean
}

export interface ValidationWarning {
  code: string
  path: string
  message: string
}

/** RFC 9457 body (SDD §5.3). Only `title` is guaranteed: a non-JSON error body yields just that. */
export interface Problem {
  type?: string
  title: string
  status?: number
  detail?: string
  instance?: string
  requestId?: string
  retryable?: boolean
}

export interface Health {
  status: string
  mode: 'live' | 'mock'
  model: string
  promptVersion: string
  effort: string
}

export interface SampleInfo {
  id: string
  title: string
  useCase: string
  documentName: string
  backlogName: string
}
