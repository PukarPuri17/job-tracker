import { useEffect, useRef, useState } from 'react'
import { STATUS_LABELS, toInput, type Application, type ApplicationInput } from './api'
import { ApplicationForm } from './ApplicationForm'
import { relativeDays, shortDate } from './format'
import { CloseIcon, ExternalIcon } from './icons'
import { MatchBadge } from './MatchBadge'
import { SponsorBadge } from './SponsorBadge'

export type PanelState = { kind: 'new' } | { kind: 'view'; id: number }

interface Props {
  state: PanelState
  app: Application | undefined
  onClose: () => void
  onCreate: (input: ApplicationInput) => Promise<void>
  onUpdate: (app: Application, input: ApplicationInput) => Promise<void>
  onDelete: (app: Application) => void
}

/** Beside the list on wide screens, over it on narrow ones: add a new application, or read and edit one. */
export function ApplicationPanel({ state, app, onClose, onCreate, onUpdate, onDelete }: Props) {
  const [editing, setEditing] = useState(false)
  const headingRef = useRef<HTMLHeadingElement>(null)
  // Tracker keys this panel by application, so each one opens fresh; focus follows it for keyboard and screen-reader users.
  useEffect(() => { headingRef.current?.focus() }, [])

  const title = state.kind === 'new' ? 'Add an application' : editing ? `Edit ${app?.company}` : app?.company

  return (
    <aside className="panel" aria-labelledby="panel-title">
      <div className="panel-head">
        <div>
          <h2 id="panel-title" ref={headingRef} tabIndex={-1}>{title}</h2>
          {state.kind === 'view' && app && !editing && <p className="role">{app.role}</p>}
        </div>
        <button type="button" className="btn btn-icon" onClick={onClose} aria-label="Close panel"><CloseIcon /></button>
      </div>

      {state.kind === 'new' && <ApplicationForm submitLabel="Add application" onSubmit={onCreate} onCancel={onClose} />}

      {state.kind === 'view' && app && editing && (
        <ApplicationForm key={app.id} initial={toInput(app)} submitLabel="Save changes"
          onSubmit={async input => { await onUpdate(app, input); setEditing(false) }}
          onCancel={() => setEditing(false)} />
      )}

      {state.kind === 'view' && app && !editing && <Details app={app} onEdit={() => setEditing(true)} onDelete={() => onDelete(app)} />}
    </aside>
  )
}

function Details({ app, onEdit, onDelete }: { app: Application; onEdit: () => void; onDelete: () => void }) {
  const match = app.match
  return (
    <div className="details">
      <section className="detail-block" aria-label="Resume match">
        <h3>Resume match</h3>
        {match ? <>
          <MatchBadge match={match} />
          <p className="score">Score <span className="num">{match.score}</span></p>
          {match.matchedSkills.length > 0 && <p className="skills">Your resume shows: {match.matchedSkills.join(', ')}</p>}
          <p className="hint">The score blends how close the posting's meaning is to your resume with how many of its skills you show. Treat it as a guide, not a verdict.</p>
        </> : <p className="hint">{app.description ? 'Save your resume to see how well this job fits.' : 'Paste the job description (Edit) to see how well your resume fits.'}</p>}
      </section>

      <dl className="facts">
        <dt>Status</dt><dd><span className={`dot dot-${app.status.toLowerCase()}`} aria-hidden="true" />{STATUS_LABELS[app.status]}</dd>
        {app.appliedDate && <><dt>Applied</dt><dd>{shortDate(app.appliedDate)} <span className="muted">· {relativeDays(app.appliedDate)}</span></dd></>}
        {app.location && <><dt>Location</dt><dd>{app.location}</dd></>}
        {app.jobUrl && <><dt>Posting</dt><dd><a href={app.jobUrl} target="_blank" rel="noreferrer" className="link">
          Open posting <ExternalIcon /></a></dd></>}
        <dt>Updated</dt><dd>{shortDate(app.updatedAt)}</dd>
      </dl>

      {app.notes && <section className="detail-block"><h3>Notes</h3><p className="prose">{app.notes}</p></section>}

      {app.sponsor && <section className="detail-block"><h3>H-1B sponsorship</h3><SponsorBadge sponsor={app.sponsor} /></section>}

      {app.description && (
        <details className="detail-block posting">
          <summary><h3>Job description</h3></summary>
          <p className="prose">{app.description}</p>
        </details>
      )}

      <div className="form-actions">
        <button type="button" className="btn btn-secondary" onClick={onEdit}>Edit</button>
        <button type="button" className="btn btn-danger" onClick={onDelete} aria-label={`Delete ${app.company}`}>Delete</button>
      </div>
    </div>
  )
}
