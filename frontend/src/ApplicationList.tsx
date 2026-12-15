import { STATUSES, STATUS_LABELS, type Application, type Status } from './api'
import { MatchBadge } from './MatchBadge'
import { SponsorBadge } from './SponsorBadge'

interface Props {
  applications: Application[]
  onStatusChange: (app: Application, status: Status) => void
  onDelete: (app: Application) => void
}

export function ApplicationList({ applications, onStatusChange, onDelete }: Props) {
  if (applications.length === 0) {
    return <p className="empty">No applications here yet.</p>
  }

  return (
    <ul className="list" aria-label="Applications">
      {applications.map(app => (
        <li key={app.id} className="card item">
          <div className="item-main">
            <h3>{app.company}</h3>
            <p className="role">{app.role}</p>
            <SponsorBadge sponsor={app.sponsor} />
            <MatchBadge match={app.match} />
            <p className="meta">
              {[app.location, app.appliedDate && `Applied ${app.appliedDate}`].filter(Boolean).join(' · ')}
              {app.jobUrl && <> · <a href={app.jobUrl} target="_blank" rel="noreferrer">Posting</a></>}
            </p>
            {app.notes && <p className="notes">{app.notes}</p>}
          </div>
          <div className="item-actions">
            <select
              aria-label={`Status for ${app.company}`}
              className={`status status-${app.status.toLowerCase()}`}
              value={app.status}
              onChange={e => onStatusChange(app, e.target.value as Status)}
            >
              {STATUSES.map(s => <option key={s} value={s}>{STATUS_LABELS[s]}</option>)}
            </select>
            <button type="button" className="link-danger" onClick={() => onDelete(app)}
              aria-label={`Delete ${app.company}`}>
              Delete
            </button>
          </div>
        </li>
      ))}
    </ul>
  )
}
