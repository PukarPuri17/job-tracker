import { useCallback, useEffect, useRef, useState } from 'react'
import { api, STATUSES, STATUS_LABELS, toInput, type Application, type ApplicationInput, type Status, type User } from './api'
import { ApplicationList } from './ApplicationList'
import { ApplicationPanel, type PanelState } from './ApplicationPanel'
import { SORT_LABELS, sortApplications, type SortKey } from './format'
import { Mark, PlusIcon, SearchIcon } from './icons'
import { ResumePanel } from './ResumePanel'

interface Props {
  user: User
  onLogout: () => void
}

interface Toast { id: number; message: string; undo?: () => void }

const SORT_KEY = 'jobtracker.sort'
const readSort = (): SortKey => {
  const saved = localStorage.getItem(SORT_KEY)
  return saved && saved in SORT_LABELS ? (saved as SortKey) : 'updated'
}

const plural = (n: number, word: string) => `${n} ${n === 1 ? word : `${word}s`}`

/** The signed-in view: the user's own applications. */
export function Tracker({ user, onLogout }: Props) {
  const [applications, setApplications] = useState<Application[]>([])
  const [filter, setFilter] = useState<Status | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [query, setQuery] = useState('')
  const [results, setResults] = useState<Application[] | null>(null)
  const [sort, setSort] = useState<SortKey>(readSort)
  const [panel, setPanel] = useState<PanelState | null>(null)
  const [toast, setToast] = useState<Toast | null>(null)
  const searchRef = useRef<HTMLInputElement>(null)

  useEffect(() => {
    const q = query.trim()
    if (!q) return
    let cancelled = false
    const timer = setTimeout(() => {   // wait for a pause in typing instead of one request per key
      api.search(q)
        .then(found => { if (!cancelled) setResults(found) })
        .catch(() => { if (!cancelled) setError('Search failed. Check your connection and try again.') })
    }, 250)
    return () => { cancelled = true; clearTimeout(timer) }
  }, [query])

  // a new resume changes every match, so the list is fetched again after a save
  const [version, setVersion] = useState(0)

  useEffect(() => {
    let cancelled = false   // ignore a late response if the component has unmounted
    api.list()
      .then(data => { if (!cancelled) setApplications(data) })
      .catch(() => { if (!cancelled) setError('Could not reach the server. Is the back end running?') })
      .finally(() => { if (!cancelled) setLoading(false) })
    return () => { cancelled = true }
  }, [version])

  useEffect(() => {
    if (!toast) return
    const timer = setTimeout(() => setToast(null), 6000)
    return () => clearTimeout(timer)
  }, [toast])

  const notify = useCallback((message: string, undo?: () => void) => setToast({ id: Date.now(), message, undo }), [])

  // N adds an application, / jumps to search, Esc closes the panel; ignored while typing in a field.
  useEffect(() => {
    function onKey(e: KeyboardEvent) {
      const typing = (e.target as HTMLElement).closest('input, textarea, select, [contenteditable]')
      if (e.key === 'Escape' && panel) { setPanel(null); return }
      if (typing || e.metaKey || e.ctrlKey || e.altKey) return
      if (e.key === '/') { e.preventDefault(); searchRef.current?.focus() }
      if (e.key === 'n' || e.key === 'N') { e.preventDefault(); setPanel({ kind: 'new' }) }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [panel])

  const replace = (updated: Application) => {
    const swap = (list: Application[]) => list.map(a => (a.id === updated.id ? updated : a))
    setApplications(swap)
    setResults(prev => prev && swap(prev))
  }
  const drop = (id: number) => {
    setApplications(prev => prev.filter(a => a.id !== id))
    setResults(prev => prev && prev.filter(a => a.id !== id))
  }

  async function handleCreate(input: ApplicationInput) {
    const created = await api.create(input)
    setApplications(prev => [created, ...prev])
    setPanel({ kind: 'view', id: created.id })
    notify(`Added ${created.company}`)
  }

  async function handleUpdate(app: Application, input: ApplicationInput) {
    replace(await api.update(app.id, input))
    notify(`Saved changes to ${app.company}`)
  }

  async function handleStatusChange(app: Application, status: Status) {
    try {
      replace(await api.update(app.id, { ...toInput(app), status }))
      notify(`${app.company} moved to ${STATUS_LABELS[status]}`, async () => {
        try { replace(await api.update(app.id, toInput(app))) } catch { setError(`Could not undo the change to ${app.company}.`) }
      })
    } catch {
      setError(`Could not update ${app.company}. Try again.`)
    }
  }

  async function handleDelete(app: Application) {
    try {
      await api.remove(app.id)
      drop(app.id)
      setPanel(null)
      // Undo puts it back as a new record; the server recomputes its match and sponsor data.
      notify(`Deleted ${app.company}`, async () => {
        try {
          const restored = await api.create(toInput(app))
          setApplications(prev => [restored, ...prev])
        } catch { setError(`Could not restore ${app.company}.`) }
      })
    } catch {
      setError(`Could not delete ${app.company}. Try again.`)
    }
  }

  function changeSort(key: SortKey) {
    setSort(key)
    localStorage.setItem(SORT_KEY, key)
  }

  const counts = STATUSES.map(s => ({ status: s, count: applications.filter(a => a.status === s).length }))
  const searching = query.trim() !== '' && results !== null
  const pool = searching ? results : applications
  const shown = sortApplications(filter ? pool.filter(a => a.status === filter) : pool, sort)
  const selected = panel?.kind === 'view' ? applications.find(a => a.id === panel.id) : undefined
  const hasAny = applications.length > 0

  let subtitle = loading ? 'Loading…' : plural(applications.length, 'application')
  if (!loading && searching) subtitle = `${plural(shown.length, 'result')} for “${query.trim()}”${filter ? ` in ${STATUS_LABELS[filter]}` : ''}`
  else if (!loading && filter) subtitle = `${shown.length} of ${applications.length} · ${STATUS_LABELS[filter]}`

  return (
    <div className="app">
      <header className="topbar">
        <div className="brand"><Mark /><span className="brand-name">Job Application Tracker</span></div>
        <div className="account">
          <span className="user">{user.displayName}</span>
          <button type="button" className="link" onClick={onLogout}>Sign out</button>
        </div>
      </header>

      <main className={panel ? 'workspace with-panel' : 'workspace'}>
        <div className="main-col">
          <div className="page-head">
            <div>
              <h1>Applications</h1>
              <p className="subtitle" aria-live="polite">{subtitle}</p>
            </div>
            <button type="button" className="btn btn-primary" onClick={() => setPanel({ kind: 'new' })}
              aria-keyshortcuts="N">
              <PlusIcon /> Add application
            </button>
          </div>

          {error && <p className="error banner" role="alert">{error}</p>}

          <ResumePanel onSaved={() => setVersion(v => v + 1)} />

          {hasAny && (
            <div className="toolbar">
              <div className="search">
                <SearchIcon />
                <input ref={searchRef} type="search" placeholder="Search company, role, location, notes"
                  aria-label="Search applications" aria-keyshortcuts="/" value={query}
                  onChange={e => setQuery(e.target.value)} maxLength={200} />
                <kbd aria-hidden="true">/</kbd>
              </div>
              <label className="sort">
                <span>Sort</span>
                <select value={sort} onChange={e => changeSort(e.target.value as SortKey)} aria-label="Sort applications">
                  {Object.entries(SORT_LABELS).map(([k, label]) => <option key={k} value={k}>{label}</option>)}
                </select>
              </label>
            </div>
          )}

          {hasAny && (
            <nav className="filters" aria-label="Filter by status">
              <button type="button" className="chip" aria-pressed={filter === null} onClick={() => setFilter(null)}>
                All <span className="num">{applications.length}</span>
              </button>
              {counts.filter(c => c.count > 0 || c.status === filter || ['SAVED', 'APPLIED', 'INTERVIEWING', 'OFFER'].includes(c.status))
                .map(({ status, count }) => (
                  <button key={status} type="button" className="chip" aria-pressed={filter === status}
                    onClick={() => setFilter(filter === status ? null : status)}>
                    <span className={`dot dot-${status.toLowerCase()}`} aria-hidden="true" />
                    {STATUS_LABELS[status]} <span className="num">{count}</span>
                  </button>
                ))}
            </nav>
          )}

          <section aria-label="Your applications">
            {loading ? <SkeletonList />
              : !hasAny ? <EmptyState onAdd={() => setPanel({ kind: 'new' })} />
                : shown.length === 0
                  ? <p className="empty">{searching ? `Nothing matches “${query.trim()}”.` : `No ${filter ? STATUS_LABELS[filter] : ''} applications yet.`}{' '}
                    <button type="button" className="link" onClick={() => { setFilter(null); setQuery('') }}>Show all</button></p>
                  : <ApplicationList applications={shown} selectedId={selected?.id ?? null}
                    onOpen={a => setPanel({ kind: 'view', id: a.id })} onStatusChange={handleStatusChange} />}
          </section>
        </div>

        {panel && (
          <ApplicationPanel key={panel.kind === 'new' ? 'new' : panel.id} state={panel} app={selected} onClose={() => setPanel(null)}
            onCreate={handleCreate} onUpdate={handleUpdate} onDelete={handleDelete} />
        )}
      </main>

      <div className="toast-region" aria-live="polite">
        {toast && (
          <div className="toast" key={toast.id}>
            <span>{toast.message}</span>
            {toast.undo && <button type="button" className="link" onClick={() => { toast.undo?.(); setToast(null) }}>Undo</button>}
          </div>
        )}
      </div>
    </div>
  )
}

function EmptyState({ onAdd }: { onAdd: () => void }) {
  return (
    <div className="empty-state">
      <h2>Start your pipeline</h2>
      <ol>
        <li><strong>Paste your resume</strong> above, once.</li>
        <li><strong>Add an application</strong> and paste its job posting.</li>
        <li><strong>See your fit</strong>: how well you match and which skills the posting wants that your resume doesn't show.</li>
      </ol>
      <button type="button" className="btn btn-primary" onClick={onAdd}><PlusIcon /> Add your first application</button>
    </div>
  )
}

function SkeletonList() {
  return (
    <ul className="list" aria-hidden="true">
      {[0, 1, 2].map(i => <li key={i} className="item skeleton"><span /><span /><span /></li>)}
    </ul>
  )
}
