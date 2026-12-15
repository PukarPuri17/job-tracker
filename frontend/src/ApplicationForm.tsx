import { useEffect, useState, type FormEvent } from 'react'
import { api, ApiError, STATUSES, STATUS_LABELS, type ApplicationInput, type SponsorLookup } from './api'

/** Waits until typing pauses, then asks the API whether the company sponsors H-1B. */
function useSponsorHint(company: string) {
  const [hint, setHint] = useState<SponsorLookup | null>(null)
  useEffect(() => {
    let cancelled = false
    const timer = setTimeout(() => {
      if (company.trim().length < 2) {
        setHint(null)
        return
      }
      api.lookupSponsor(company)
        .then(result => { if (!cancelled) setHint(result) })
        .catch(() => { if (!cancelled) setHint(null) })
    }, 450)
    return () => { cancelled = true; clearTimeout(timer) }
  }, [company])
  return hint
}

function hintText(hint: SponsorLookup): string {
  const top = hint.matches[0]
  if (hint.matchType === 'NONE' || !top) return `No H-1B filings found for this name (${hint.dataPeriod})`
  const summary = `H-1B · ${top.totalFilings} filings, ${top.entryTechFilings} entry-level tech (${hint.dataPeriod})`
  return hint.matchType === 'SIMILAR'
    ? `Closest match ${top.employerName}: sponsors ${summary}`
    : `Sponsors ${summary}`
}

const EMPTY: ApplicationInput = {
  company: '', role: '', status: 'APPLIED', location: '', jobUrl: '', appliedDate: '', notes: '', description: '',
}

interface Props {
  onSubmit: (input: ApplicationInput) => Promise<void>
}

export function ApplicationForm({ onSubmit }: Props) {
  const [form, setForm] = useState<ApplicationInput>(EMPTY)
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState('')
  const [saving, setSaving] = useState(false)
  const sponsorHint = useSponsorHint(form.company)

  const set = (field: keyof ApplicationInput) => (value: string) => {
    setForm({ ...form, [field]: value })
    setErrors({ ...errors, [field]: '' })
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setFormError('')
    setSaving(true)
    try {
      await onSubmit(form)
      setForm(EMPTY)
      setErrors({})
    } catch (err) {
      if (err instanceof ApiError && Object.keys(err.fieldErrors).length > 0) {
        setErrors(err.fieldErrors)
      } else {
        setFormError(err instanceof Error ? err.message : 'Could not save')
      }
    } finally {
      setSaving(false)
    }
  }

  const field = (name: keyof ApplicationInput, label: string, input: React.ReactNode) => (
    <label className="field">
      <span>{label}</span>
      {input}
      {errors[name] && <small className="error" role="alert">{errors[name]}</small>}
    </label>
  )

  return (
    <form className="card form" onSubmit={handleSubmit} noValidate aria-label="Add application">
      <h2>Add an application</h2>
      {/* Locked while saving, so typing is not erased when the form resets (QA BUG-003). */}
      <fieldset className="fields" disabled={saving}>
      <div className="grid">
        {field('company', 'Company *', <>
          <input value={form.company} onChange={e => set('company')(e.target.value)} placeholder="Best Buy" />
          {sponsorHint && form.company.trim().length >= 2 && (
            <small className={`hint ${sponsorHint.matchType === 'NONE' ? 'hint-none' : 'hint-yes'}`} aria-live="polite">
              {hintText(sponsorHint)}
            </small>
          )}
        </>)}
        {field('role', 'Role *',
          <input value={form.role} onChange={e => set('role')(e.target.value)} placeholder="Software Engineer I" />)}
        {field('status', 'Status',
          <select value={form.status} onChange={e => set('status')(e.target.value)}>
            {STATUSES.map(s => <option key={s} value={s}>{STATUS_LABELS[s]}</option>)}
          </select>)}
        {field('appliedDate', 'Date applied',
          <input type="date" value={form.appliedDate} onChange={e => set('appliedDate')(e.target.value)} />)}
        {field('location', 'Location',
          <input value={form.location} onChange={e => set('location')(e.target.value)} placeholder="Minneapolis, MN" />)}
        {field('jobUrl', 'Job posting link',
          <input value={form.jobUrl} onChange={e => set('jobUrl')(e.target.value)} placeholder="https://..." />)}
      </div>
      {field('notes', 'Notes',
        <textarea rows={2} value={form.notes} onChange={e => set('notes')(e.target.value)} />)}
      {field('description', 'Job description (paste the posting to match it against your resume)',
        <textarea rows={4} value={form.description} maxLength={20000}
          onChange={e => set('description')(e.target.value)} />)}
      </fieldset>
      {formError && <p className="error" role="alert">{formError}</p>}
      <button type="submit" disabled={saving}>{saving ? 'Saving…' : 'Add application'}</button>
    </form>
  )
}
