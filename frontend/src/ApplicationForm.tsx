import { useEffect, useId, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { api, ApiError, STATUSES, STATUS_LABELS, type ApplicationInput, type SponsorLookup } from './api'
import { friendlyError } from './format'

/** Waits until typing pauses, then asks the API whether the company sponsors H-1B. */
function useSponsorHint(company: string, enabled: boolean) {
  const [hint, setHint] = useState<SponsorLookup | null>(null)
  useEffect(() => {
    if (!enabled) return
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
  }, [company, enabled])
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

const EMPTY_INPUT: ApplicationInput = {
  company: '', role: '', status: 'APPLIED', location: '', jobUrl: '', appliedDate: '', notes: '', description: '',
}

const FIELD_ORDER = ['company', 'role', 'status', 'appliedDate', 'location', 'jobUrl', 'notes', 'description'] as const

/** Checks the required fields before anything is sent, so the common mistake never round-trips. */
function validate(form: ApplicationInput): Record<string, string> {
  const errors: Record<string, string> = {}
  if (!form.company.trim()) errors.company = 'Enter the company name'
  if (!form.role.trim()) errors.role = 'Enter the role'
  if (form.jobUrl?.trim() && !/^https?:\/\//i.test(form.jobUrl.trim())) errors.jobUrl = 'Links start with http:// or https://'
  return errors
}

interface Props {
  initial?: ApplicationInput
  submitLabel: string
  onSubmit: (input: ApplicationInput) => Promise<void>
  onCancel?: () => void
}

export function ApplicationForm({ initial = EMPTY_INPUT, submitLabel, onSubmit, onCancel }: Props) {
  const [form, setForm] = useState<ApplicationInput>(initial)
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState('')
  const [saving, setSaving] = useState(false)
  const editing = initial !== EMPTY_INPUT
  const sponsorHint = useSponsorHint(form.company, !editing)
  const formRef = useRef<HTMLFormElement>(null)
  const id = useId()

  const set = (field: keyof ApplicationInput) => (value: string) => {
    setForm({ ...form, [field]: value })
    if (errors[field]) setErrors({ ...errors, [field]: '' })
  }

  function showErrors(found: Record<string, string>) {
    setErrors(found)
    const first = FIELD_ORDER.find(f => found[f])
    if (first) requestAnimationFrame(() => formRef.current?.querySelector<HTMLElement>(`[name="${first}"]`)?.focus())
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setFormError('')
    const local = validate(form)
    if (Object.keys(local).length > 0) return showErrors(local)
    setSaving(true)
    try {
      await onSubmit(form)
      if (!editing) setForm(EMPTY_INPUT)
      setErrors({})
    } catch (err) {
      if (err instanceof ApiError && Object.keys(err.fieldErrors).length > 0) {
        showErrors(Object.fromEntries(Object.entries(err.fieldErrors).map(([f, m]) => [f, friendlyError(f, m)])))
      } else {
        setFormError(err instanceof Error ? err.message : 'Could not save. Try again.')
      }
    } finally {
      setSaving(false)
    }
  }

  const errorId = (name: string) => `${id}-${name}-error`
  const control = (name: keyof ApplicationInput) => ({
    name,
    id: `${id}-${name}`,
    'aria-invalid': errors[name] ? true : undefined,
    'aria-describedby': errors[name] ? errorId(name) : undefined,
  })
  const field = (name: keyof ApplicationInput, label: ReactNode, input: ReactNode, extra?: ReactNode) => (
    <div className="field">
      <label className="label" htmlFor={`${id}-${name}`}>{label}</label>
      {input}
      {errors[name] && <small id={errorId(name)} className="error" role="alert">{errors[name]}</small>}
      {extra}
    </div>
  )
  const required = (text: string) => <>{text} <span className="req" aria-hidden="true">*</span></>

  return (
    <form ref={formRef} className="form" onSubmit={handleSubmit} noValidate
      aria-label={editing ? 'Edit application' : 'Add application'}>
      {/* Locked while saving, so typing is not erased when the form resets (QA BUG-003). */}
      <fieldset className="fields" disabled={saving}>
        <div className="grid">
          {field('company', required('Company'),
            <input {...control('company')} value={form.company} required autoComplete="organization"
              onChange={e => set('company')(e.target.value)} placeholder="e.g. Acme Corp" />,
            sponsorHint && !errors.company && form.company.trim().length >= 2 && (
              <small className="hint" aria-live="polite">{hintText(sponsorHint)}</small>
            ))}
          {field('role', required('Role'),
            <input {...control('role')} value={form.role} required
              onChange={e => set('role')(e.target.value)} placeholder="e.g. Software Engineer I" />)}
          {field('status', 'Status',
            <select {...control('status')} value={form.status} onChange={e => set('status')(e.target.value)}>
              {STATUSES.map(s => <option key={s} value={s}>{STATUS_LABELS[s]}</option>)}
            </select>)}
          {field('appliedDate', 'Date applied',
            <input {...control('appliedDate')} type="date" value={form.appliedDate}
              onChange={e => set('appliedDate')(e.target.value)} />)}
          {field('location', 'Location',
            <input {...control('location')} value={form.location}
              onChange={e => set('location')(e.target.value)} placeholder="e.g. Minneapolis, MN" />)}
          {field('jobUrl', 'Job posting link',
            <input {...control('jobUrl')} type="url" inputMode="url" value={form.jobUrl}
              onChange={e => set('jobUrl')(e.target.value)} placeholder="https://" />)}
        </div>
        {field('notes', 'Notes',
          <textarea {...control('notes')} rows={2} value={form.notes} onChange={e => set('notes')(e.target.value)} />)}
        {field('description', 'Job description',
          <textarea {...control('description')} rows={5} value={form.description} maxLength={20000}
            onChange={e => set('description')(e.target.value)} />,
          <small className="hint">Paste the posting to see how well your resume fits it.</small>)}
      </fieldset>
      {formError && <p className="error" role="alert">{formError}</p>}
      <div className="form-actions">
        <button type="submit" className="btn btn-primary" disabled={saving}>{saving ? 'Saving…' : submitLabel}</button>
        {onCancel && <button type="button" className="btn btn-quiet" onClick={onCancel} disabled={saving}>Cancel</button>}
      </div>
    </form>
  )
}
