import type { MouseEvent } from 'react'
import { STATUSES, STATUS_LABELS, type Application, type Status } from './api'
import { shortDate } from './format'
import { MatchBadge } from './MatchBadge'
import { SponsorTag } from './SponsorBadge'

interface Props {
  applications: Application[]
  selectedId: number | null
  onOpen: (app: Application) => void
  onStatusChange: (app: Application, status: Status) => void
}

export function ApplicationList({ applications, selectedId, onOpen, onStatusChange }: Props) {
  // The whole card is a click target for the mouse; the company name is the real button for keyboards.
  const openFromCard = (app: Application) => (event: MouseEvent) => {
    if ((event.target as HTMLElement).closest('select, a, button')) return
    onOpen(app)
  }

  return (
    <ul className="list" aria-label="Applications">
      {applications.map(app => (
        <li key={app.id} className={app.id === selectedId ? 'item selected' : 'item'} onClick={openFromCard(app)}>
          <div className="item-head">
            <div className="item-title">
              <h3><button type="button" className="item-open" onClick={() => onOpen(app)}
                aria-label={`Open ${app.company}`}>{app.company}</button></h3>
              <p className="role">{app.role}</p>
            </div>
            <select
              aria-label={`Status for ${app.company}`}
              className={`status status-${app.status.toLowerCase()}`}
              value={app.status}
              onChange={e => onStatusChange(app, e.target.value as Status)}
            >
              {STATUSES.map(s => <option key={s} value={s}>{STATUS_LABELS[s]}</option>)}
            </select>
          </div>
          <MatchBadge match={app.match} />
          <p className="meta">
            {app.location && <span>{app.location}</span>}
            {app.appliedDate && <span>Applied {shortDate(app.appliedDate)}</span>}
            <SponsorTag sponsor={app.sponsor} />
          </p>
        </li>
      ))}
    </ul>
  )
}
