import type { Application } from './api'

/** Date-only strings ("2026-12-10") are read as local dates, so they never shift a day across time zones. */
function toDate(value: string): Date {
  const [y, m, d] = value.slice(0, 10).split('-').map(Number)
  return new Date(y, m - 1, d)
}

const sameYear = new Intl.DateTimeFormat('en-US', { month: 'short', day: 'numeric' })
const otherYear = new Intl.DateTimeFormat('en-US', { month: 'short', day: 'numeric', year: 'numeric' })

/** "Dec 10", or "Dec 10, 2025" outside the current year. */
export function shortDate(value: string, today = new Date()): string {
  const date = toDate(value)
  return (date.getFullYear() === today.getFullYear() ? sameYear : otherYear).format(date)
}

/** "today", "yesterday", "5 days ago", "3 weeks ago". */
export function relativeDays(value: string, today = new Date()): string {
  const start = new Date(today.getFullYear(), today.getMonth(), today.getDate())
  const days = Math.round((start.getTime() - toDate(value).getTime()) / 86_400_000)
  if (days <= 0) return 'today'
  if (days === 1) return 'yesterday'
  if (days < 14) return `${days} days ago`
  if (days < 60) return `${Math.round(days / 7)} weeks ago`
  return `${Math.round(days / 30)} months ago`
}

const FIELD_NAMES: Record<string, string> = {
  company: 'the company name', role: 'the role', email: 'your email', password: 'a password',
  displayName: 'your name', jobUrl: 'a link', appliedDate: 'a date', content: 'your resume',
}
const FIELD_LABELS: Record<string, string> = {
  jobUrl: 'Link', appliedDate: 'Date', displayName: 'Name', content: 'Resume',
}

/** Turns a validation message from the API ("must not be blank") into a sentence that says what to do. */
export function friendlyError(field: string, message: string): string {
  if (/must not be (blank|null|empty)/i.test(message)) return `Enter ${FIELD_NAMES[field] ?? 'a value'}`
  const label = FIELD_LABELS[field] ?? field.charAt(0).toUpperCase() + field.slice(1)
  return /^[a-z]/.test(message) ? `${label} ${message}` : message
}

export type SortKey = 'updated' | 'applied' | 'match' | 'company'

export const SORT_LABELS: Record<SortKey, string> = {
  updated: 'Recently updated', applied: 'Date applied', match: 'Best match', company: 'Company A–Z',
}

/** Sorts a copy; "updated" keeps the server's order (newest change first). */
export function sortApplications(list: Application[], key: SortKey): Application[] {
  const copy = [...list]
  if (key === 'applied') copy.sort((a, b) => (b.appliedDate ?? '').localeCompare(a.appliedDate ?? ''))
  if (key === 'match') copy.sort((a, b) => (b.match?.score ?? -1) - (a.match?.score ?? -1))
  if (key === 'company') copy.sort((a, b) => a.company.localeCompare(b.company))
  return copy
}
