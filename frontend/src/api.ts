export const STATUSES = ['SAVED', 'APPLIED', 'INTERVIEWING', 'OFFER', 'REJECTED', 'WITHDRAWN'] as const
export type Status = (typeof STATUSES)[number]

export const STATUS_LABELS: Record<Status, string> = {
  SAVED: 'Saved',
  APPLIED: 'Applied',
  INTERVIEWING: 'Interviewing',
  OFFER: 'Offer',
  REJECTED: 'Rejected',
  WITHDRAWN: 'Withdrawn',
}

export type MatchType = 'EXACT' | 'SIMILAR' | 'NONE'

/** H-1B sponsorship summary for a company (U.S. Department of Labor data). */
export interface SponsorInfo {
  matchType: MatchType
  employerName: string | null
  totalFilings: number | null
  entryTechFilings: number | null
  medianEntryWage: number | null
  dataPeriod: string
}

export interface SponsorLookup {
  query: string
  matchType: MatchType
  matches: { employerName: string; totalFilings: number; entryTechFilings: number; medianEntryWage: number | null }[]
  dataPeriod: string
}

/** How well the saved resume fits a posting (computed on the server). */
export interface Match {
  fit: 'STRONG' | 'PARTIAL' | 'WEAK'
  score: number
  matchedSkills: string[]
  missingSkills: string[]
}

export interface Application {
  sponsor: SponsorInfo | null
  match: Match | null
  description: string | null
  id: number
  company: string
  role: string
  status: Status
  location: string | null
  jobUrl: string | null
  appliedDate: string | null
  notes: string | null
  createdAt: string
  updatedAt: string
}

export interface ApplicationInput {
  company: string
  role: string
  status: Status
  location?: string
  jobUrl?: string
  appliedDate?: string
  notes?: string
  description?: string
}

/** Thrown for non-2xx responses; carries the API's per-field validation messages. */
export class ApiError extends Error {
  readonly status: number
  readonly fieldErrors: Record<string, string>

  constructor(status: number, message: string, fieldErrors: Record<string, string> = {}) {
    super(message)
    this.status = status
    this.fieldErrors = fieldErrors
  }
}

const BASE = '/api/applications'

/** Spring Security puts the CSRF token in a readable XSRF-TOKEN cookie; it must be echoed in a header. */
function csrfToken(): string | undefined {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/)
  return match ? decodeURIComponent(match[1]) : undefined
}

/** Called when the server says the session has ended, so the app can show the sign-in screen. */
let onUnauthorized: () => void = () => {}
export function setUnauthorizedHandler(handler: () => void) {
  onUnauthorized = handler
}

/**
 * The server deletes the CSRF cookie at sign-out, so the next sign-in would be refused (QA BUG-002).
 * Any GET makes the server issue a fresh token, so fetch one when it is missing.
 */
async function ensureCsrfToken(): Promise<string | undefined> {
  if (!csrfToken()) {
    await fetch('/api/auth/me', { credentials: 'same-origin' })
  }
  return csrfToken()
}

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const headers: Record<string, string> = {}
  if (init?.body) headers['Content-Type'] = 'application/json'
  const method = init?.method ?? 'GET'
  if (method !== 'GET') {
    const token = await ensureCsrfToken()
    if (token) headers['X-XSRF-TOKEN'] = token
  }

  const response = await fetch(url, { ...init, headers, credentials: 'same-origin' })
  if (response.status === 401 && !url.startsWith('/api/auth/')) {
    onUnauthorized()
  }
  if (!response.ok) {
    const problem = await response.json().catch(() => ({}))
    throw new ApiError(response.status, problem.detail ?? `Request failed (${response.status})`, problem.errors)
  }
  return (response.status === 204 ? undefined : await response.json()) as T
}

/** Empty optional fields are sent as null rather than "". */
function clean(input: ApplicationInput) {
  const blankToNull = (v?: string) => (v && v.trim() ? v.trim() : null)
  return {
    company: input.company.trim(),
    role: input.role.trim(),
    status: input.status,
    location: blankToNull(input.location),
    jobUrl: blankToNull(input.jobUrl),
    appliedDate: blankToNull(input.appliedDate),
    notes: blankToNull(input.notes),
    description: blankToNull(input.description),
  }
}

export const api = {
  list: (status?: Status) => request<Application[]>(status ? `${BASE}?status=${status}` : BASE),
  search: (q: string) => request<Application[]>(`${BASE}/search?q=${encodeURIComponent(q)}`),
  create: (input: ApplicationInput) =>
    request<Application>(BASE, { method: 'POST', body: JSON.stringify(clean(input)) }),
  update: (id: number, input: ApplicationInput) =>
    request<Application>(`${BASE}/${id}`, { method: 'PUT', body: JSON.stringify(clean(input)) }),
  remove: (id: number) => request<void>(`${BASE}/${id}`, { method: 'DELETE' }),
  lookupSponsor: (company: string) =>
    request<SponsorLookup>(`/api/sponsors/lookup?company=${encodeURIComponent(company)}`),
}

export const resume = {
  /** null when no resume has been saved yet (the API answers 204). */
  get: () => request<{ content: string; updatedAt: string } | undefined>('/api/resume').then(r => r ?? null),
  save: (content: string) =>
    request<{ content: string; updatedAt: string }>('/api/resume', { method: 'PUT', body: JSON.stringify({ content }) }),
}

export interface User {
  id: number
  email: string
  displayName: string
}

export const auth = {
  /** Also makes the server set the CSRF cookie that later sign-in requests need. */
  me: () => request<{ authenticated: boolean; user: User | null }>('/api/auth/me'),
  login: (email: string, password: string) =>
    request<User>('/api/auth/login', { method: 'POST', body: JSON.stringify({ email, password }) }),
  register: (email: string, password: string, displayName: string) =>
    request<User>('/api/auth/register', { method: 'POST', body: JSON.stringify({ email, password, displayName }) }),
  logout: () => request<void>('/api/auth/logout', { method: 'POST' }),
}

/** Turns a saved application back into form input, e.g. to change only its status. */
export function toInput(a: Application): ApplicationInput {
  return {
    company: a.company,
    role: a.role,
    status: a.status,
    location: a.location ?? '',
    jobUrl: a.jobUrl ?? '',
    appliedDate: a.appliedDate ?? '',
    notes: a.notes ?? '',
    description: a.description ?? '',
  }
}
