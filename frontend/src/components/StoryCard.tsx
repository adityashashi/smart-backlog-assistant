import type { Story } from '../types.ts'

interface IdsProps {
  ids: string[]
  unknown: Set<string>
  /** Requirement id to source quote, shown on hover. */
  quotes?: Map<string, string>
}

export function Ids({ ids, unknown, quotes }: IdsProps) {
  if (ids.length === 0) return <span className="muted">none</span>
  return (
    <span className="ids">
      {ids.map((id, i) => (
        <span key={`${id}-${i}`}>
          <code title={quotes?.get(id)}>{id}</code>
          {unknown.has(id) && <span className="badge bad">unknown id</span>}
        </span>
      ))}
    </span>
  )
}

interface Props {
  story: Story
  unsupported: boolean
  unknown: Set<string>
  quotes: Map<string, string>
}

export function StoryCard({ story, unsupported, unknown, quotes }: Props) {
  return (
    <article className="card" aria-labelledby={`story-${story.id}`}>
      <header className="card-head">
        <h3 id={`story-${story.id}`}>{`${story.id}. ${story.title}`}</h3>
        <span className={`badge ${story.priority}`}>{story.priority}</span>
        <span className="badge">{story.category}</span>
        <span className="badge">Size {story.estimate}</span>
        {unsupported && <span className="badge bad">unsupported</span>}
      </header>
      <p className="as-a">{`As a ${story.role}, I want ${story.goal}, so that ${story.benefit}`}</p>
      <p>{story.description}</p>
      <p className="muted">Priority rationale: {story.priorityRationale}</p>
      <h4>Acceptance criteria</h4>
      <ol>
        {story.acceptanceCriteria.map((ac, i) => (
          <li key={i}>
            <b>Given</b> {ac.given}, <b>when</b> {ac.when}, <b>then</b> {ac.then}
          </li>
        ))}
      </ol>
      <dl>
        <dt>Sources</dt>
        <dd><Ids ids={story.sourceRefs} unknown={unknown} quotes={quotes} /></dd>
        <dt>Related backlog</dt>
        <dd><Ids ids={story.relatedBacklogIds} unknown={unknown} /></dd>
      </dl>
    </article>
  )
}
