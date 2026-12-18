import { useEffect, useState } from 'react'
import { ApiError, resume } from './api'
import { friendlyError, shortDate } from './format'
import { ChevronIcon } from './icons'

interface Props {
  /** Called after a save, so the list can reload with new match results. */
  onSaved: () => void
}

/** The user's resume as plain text. Matching runs on the server; the text is never sent anywhere else. */
export function ResumePanel({ onSaved }: Props) {
  const [text, setText] = useState('')
  const [savedAt, setSavedAt] = useState<string | null>(null)
  const [open, setOpen] = useState(false)
  const [loaded, setLoaded] = useState(false)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    let cancelled = false
    resume.get()
      .then(r => { if (!cancelled && r) { setText(r.content); setSavedAt(r.updatedAt) } })
      .catch(() => {})   // no resume yet, or offline: the panel just starts empty
      .finally(() => { if (!cancelled) setLoaded(true) })
    return () => { cancelled = true }
  }, [])

  async function save() {
    setError('')
    setSaving(true)
    try {
      const saved = await resume.save(text)
      setSavedAt(saved.updatedAt)
      setOpen(false)
      onSaved()
    } catch (err) {
      setError(err instanceof ApiError && err.fieldErrors.content
        ? friendlyError('content', err.fieldErrors.content) : 'Could not save the resume. Try again.')
    } finally {
      setSaving(false)
    }
  }

  const expanded = open || (loaded && !savedAt)

  return (
    <details className="resume" open={expanded} onToggle={e => setOpen((e.target as HTMLDetailsElement).open)}>
      <summary>
        <span className="chev" aria-hidden="true"><ChevronIcon /></span>
        <span className="resume-title">Your resume</span>
        <span className="muted">{savedAt ? `Saved ${shortDate(savedAt)}` : 'Add it to see how well each job matches'}</span>
        {savedAt && !expanded && <span className="resume-edit" aria-hidden="true">Edit</span>}
      </summary>
      <div className="resume-body">
        <div className="field">
          <label className="label" htmlFor="resume-text">Paste your resume as text</label>
          <textarea id="resume-text" rows={8} value={text} maxLength={20000} onChange={e => setText(e.target.value)} />
          <small className="hint">Matching runs inside this app. Your resume is never sent to an outside AI service.</small>
        </div>
        {error && <p className="error" role="alert">{error}</p>}
        <div className="form-actions">
          <button type="button" className="btn btn-primary" onClick={save} disabled={saving || !text.trim()}>
            {saving ? 'Saving…' : 'Save resume'}
          </button>
        </div>
      </div>
    </details>
  )
}
