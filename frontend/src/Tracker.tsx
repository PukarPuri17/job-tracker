import { useEffect, useState } from 'react'
import { api, STATUSES, STATUS_LABELS, toInput, type Application, type ApplicationInput, type Status, type User } from './api'
import { ApplicationForm } from './ApplicationForm'
import { ApplicationList } from './ApplicationList'

interface Props {
  user: User
  onLogout: () => void
}

/** The signed-in view: the user's own applications. */
export function Tracker({ user, onLogout }: Props) {
  const [applications, setApplications] = useState<Application[]>([])
  const [filter, setFilter] = useState<Status | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  useEffect(() => {
    let cancelled = false   // ignore a late response if the component has unmounted
    api.list()
      .then(data => { if (!cancelled) setApplications(data) })
      .catch(() => { if (!cancelled) setError('Could not reach the server. Is the back end running?') })
      .finally(() => { if (!cancelled) setLoading(false) })
    return () => { cancelled = true }
  }, [])

  async function handleCreate(input: ApplicationInput) {
    const created = await api.create(input)
    setApplications(prev => [created, ...prev])
  }

  async function handleStatusChange(app: Application, status: Status) {
    try {
      const updated = await api.update(app.id, { ...toInput(app), status })
      setApplications(prev => prev.map(a => (a.id === updated.id ? updated : a)))
    } catch {
      setError(`Could not update ${app.company}.`)
    }
  }

  async function handleDelete(app: Application) {
    if (!window.confirm(`Delete ${app.company} (${app.role})?`)) return
    try {
      await api.remove(app.id)
      setApplications(prev => prev.filter(a => a.id !== app.id))
    } catch {
      setError(`Could not delete ${app.company}.`)
    }
  }

  const counts = STATUSES.map(s => ({ status: s, count: applications.filter(a => a.status === s).length }))
  const shown = filter ? applications.filter(a => a.status === filter) : applications

  return (
    <main className="container">
      <header className="header">
        <div>
          <h1>Job Application Tracker</h1>
          <p className="subtitle">
            {loading ? 'Loading…' : `${applications.length} ${applications.length === 1 ? 'application' : 'applications'}`}
          </p>
        </div>
        <div className="account">
          <span>{user.displayName}</span>
          <button type="button" className="link" onClick={onLogout}>Sign out</button>
        </div>
      </header>

      <nav className="filters" aria-label="Filter by status">
        <button type="button" className={filter === null ? 'chip active' : 'chip'} onClick={() => setFilter(null)}>
          All <span>{applications.length}</span>
        </button>
        {counts.map(({ status, count }) => (
          <button key={status} type="button" className={filter === status ? 'chip active' : 'chip'}
            onClick={() => setFilter(status)}>
            {STATUS_LABELS[status]} <span>{count}</span>
          </button>
        ))}
      </nav>

      {error && <p className="error banner" role="alert">{error}</p>}

      <div className="layout">
        <ApplicationForm onSubmit={handleCreate} />
        <section aria-label="Your applications">
          {loading ? <p className="empty">Loading…</p>
            : <ApplicationList applications={shown} onStatusChange={handleStatusChange} onDelete={handleDelete} />}
        </section>
      </div>
    </main>
  )
}
