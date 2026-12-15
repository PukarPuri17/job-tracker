import { useEffect, useState } from 'react'
import { ApiError, resume } from './api'

interface Props {
  /** Called after a save, so the list can reload with new match results. */
  onSaved: () => void
}

/** The user's resume as plain text. Matching runs on the server; the text is never sent anywhere else. */
export function ResumePanel({ onSaved }: Props) {
  const [text, setText] = useState('')
  const [savedAt, setSavedAt] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    let cancelled = false
    resume.get()
      .then(r => { if (!cancelled && r) { setText(r.content); setSavedAt(r.updatedAt) } })
      .catch(() => {})   // no resume yet, or offline: the panel just starts empty
    return () => { cancelled = true }
  }, [])

  async function save() {
    setError('')
    setSaving(true)
    try {
      const saved = await resume.save(text)
      setSavedAt(saved.updatedAt)
      onSaved()
    } catch (err) {
      setError(err instanceof ApiError && err.fieldErrors.content ? `Resume ${err.fieldErrors.content}` : 'Could not save the resume.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <details className="card resume" open={!savedAt}>
      <summary>
        <h2>Your resume</h2>
        <span className="meta">{savedAt ? `Saved ${savedAt.slice(0, 10)}` : 'Add it to see how well each job matches'}</span>
      </summary>
      <label className="field">
        <span>Paste your resume as text</span>
        <textarea rows={8} value={text} maxLength={20000} onChange={e => setText(e.target.value)} />
      </label>
      {error && <p className="error" role="alert">{error}</p>}
      <button type="button" onClick={save} disabled={saving || !text.trim()}>
        {saving ? 'Saving…' : 'Save resume'}
      </button>
    </details>
  )
}
