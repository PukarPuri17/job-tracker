import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { Tracker } from './Tracker'
import type { Application, User } from './api'

const USER: User = { id: 1, email: 'pukar@example.com', displayName: 'Pukar' }
const App = () => <Tracker user={USER} onLogout={() => {}} />

function app(overrides: Partial<Application>): Application {
  return {
    id: 1, company: 'Best Buy', role: 'Software Engineer I', status: 'APPLIED',
    location: 'Richfield, MN', jobUrl: null, appliedDate: '2026-11-28', notes: null,
    createdAt: '2026-12-01T03:00:00', updatedAt: '2026-12-01T03:00:00', sponsor: null, match: null, description: null, ...overrides,
  }
}

const NO_SPONSOR = { query: '', matchType: 'NONE', matches: [], dataPeriod: 'FY2026 Q4' }

function json(body: unknown, status = 200) {
  return new Response(status === 204 ? null : JSON.stringify(body), {
    status, headers: { 'Content-Type': 'application/json' },
  })
}

/** Replaces fetch with a fake back end; returns the mock so tests can check what was sent. */
function mockApi(handler: (url: string, init?: RequestInit) => Response) {
  return vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) =>
    String(input).startsWith('/api/sponsors/') ? json(NO_SPONSOR)
      : String(input) === '/api/resume' && !init?.method ? json(null, 204)   // no resume saved yet
      : handler(String(input), init))
}

/** The form lives in a panel now: open it from the empty state's call to action. */
async function openAddForm() {
  await userEvent.click(await screen.findByRole('button', { name: 'Add your first application' }))
  return screen.getByRole('form', { name: 'Add application' })
}

describe('Tracker (signed in)', () => {
  it('lists applications from the API with counts per status', async () => {
    mockApi(() => json([app({ id: 2, company: 'Target', status: 'INTERVIEWING' }), app({ id: 1 })]))
    render(<App />)

    expect(await screen.findByText('Target')).toBeInTheDocument()
    expect(screen.getByText('Best Buy')).toBeInTheDocument()
    expect(screen.getByText('2 applications')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /Interviewing 1/ })).toBeInTheDocument()
  })

  it('filters the list when a status chip is clicked', async () => {
    mockApi(() => json([app({ id: 2, company: 'Target', status: 'INTERVIEWING' }), app({ id: 1 })]))
    render(<App />)
    await screen.findByText('Target')

    await userEvent.click(screen.getByRole('button', { name: /Interviewing 1/ }))

    const list = screen.getByRole('list', { name: 'Applications' })
    expect(within(list).getByText('Target')).toBeInTheDocument()
    expect(within(list).queryByText('Best Buy')).not.toBeInTheDocument()
  })

  it('adds a new application to the top of the list', async () => {
    const fetch = mockApi((_url, init) =>
      init?.method === 'POST' ? json(app({ id: 7, company: '3M', role: 'QA Engineer' }), 201) : json([]))
    render(<App />)
    const form = await openAddForm()

    await userEvent.type(within(form).getByLabelText(/Company/), '3M')
    await userEvent.type(within(form).getByLabelText(/Role/), 'QA Engineer')
    await userEvent.click(within(form).getByRole('button', { name: 'Add application' }))

    const list = await screen.findByRole('list', { name: 'Applications' })
    expect(within(list).getByText('3M')).toBeInTheDocument()
    const sent = JSON.parse(fetch.mock.calls.find(c => c[1]?.method === 'POST')![1]!.body as string)
    expect(sent).toMatchObject({ company: '3M', role: 'QA Engineer', status: 'APPLIED', location: null })
  })

  it('checks required fields before sending, and points at the first one', async () => {
    const fetch = mockApi(() => json([]))
    render(<App />)
    const form = await openAddForm()

    await userEvent.click(within(form).getByRole('button', { name: 'Add application' }))

    const company = within(form).getByLabelText(/Company/)
    expect(company).toHaveAttribute('aria-invalid', 'true')
    expect(company).toHaveAccessibleDescription('Enter the company name')
    await vi.waitFor(() => expect(company).toHaveFocus())
    expect(fetch.mock.calls.some(c => c[1]?.method === 'POST')).toBe(false)
  })

  it('shows the API validation errors in plain words next to the right field', async () => {
    mockApi((_url, init) => init?.method === 'POST'
      ? json({ detail: 'Validation failed', errors: { location: 'size must be between 0 and 120' } }, 400)
      : json([]))
    render(<App />)
    const form = await openAddForm()

    await userEvent.type(within(form).getByLabelText(/Company/), '3M')
    await userEvent.type(within(form).getByLabelText(/Role/), 'QA Engineer')
    await userEvent.click(within(form).getByRole('button', { name: 'Add application' }))

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('Location size must be between 0 and 120')
    expect(within(form).getByLabelText('Location')).toHaveAccessibleDescription('Location size must be between 0 and 120')
  })

  it('changing the status sends the full application with the new status', async () => {
    const fetch = mockApi((_url, init) => init?.method === 'PUT'
      ? json(app({ status: 'OFFER' }))
      : json([app({})]))
    render(<App />)
    await screen.findByText('Best Buy')

    await userEvent.selectOptions(screen.getByLabelText('Status for Best Buy'), 'OFFER')

    expect(await screen.findByRole('button', { name: /Offer 1/ })).toBeInTheDocument()
    const put = fetch.mock.calls.find(c => c[1]?.method === 'PUT')!
    expect(put[0]).toBe('/api/applications/1')
    expect(JSON.parse(put[1]!.body as string)).toMatchObject({ company: 'Best Buy', status: 'OFFER', location: 'Richfield, MN' })
  })

  it('deletes without a confirm dialog, and Undo puts the application back', async () => {
    const fetch = mockApi((_url, init) =>
      init?.method === 'DELETE' ? json(null, 204)
        : init?.method === 'POST' ? json(app({ id: 9 }), 201)
          : json([app({})]))
    render(<App />)

    await userEvent.click(await screen.findByRole('button', { name: 'Open Best Buy' }))
    await userEvent.click(screen.getByRole('button', { name: 'Delete Best Buy' }))

    expect(await screen.findByText('Deleted Best Buy')).toBeInTheDocument()
    expect(screen.queryByRole('list', { name: 'Applications' })).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Undo' }))

    const list = await screen.findByRole('list', { name: 'Applications' })
    expect(within(list).getByText('Best Buy')).toBeInTheDocument()
    const post = fetch.mock.calls.find(c => c[1]?.method === 'POST')!
    expect(JSON.parse(post[1]!.body as string)).toMatchObject({ company: 'Best Buy', role: 'Software Engineer I', location: 'Richfield, MN' })
  })

  it('shows each company’s H-1B sponsorship on its card', async () => {
    mockApi(() => json([
      app({ id: 2, company: 'Best Buy', sponsor: { matchType: 'EXACT', employerName: 'BEST BUY CO., INC.',
        totalFilings: 39, entryTechFilings: 5, medianEntryWage: 139498, dataPeriod: 'FY2026 Q4' } }),
      app({ id: 3, company: 'Tiny Startup', sponsor: { matchType: 'NONE', employerName: null,
        totalFilings: null, entryTechFilings: null, medianEntryWage: null, dataPeriod: 'FY2026 Q4' } }),
    ]))
    render(<App />)

    expect(await screen.findByText('H-1B sponsor')).toBeInTheDocument()   // a quiet tag on the card; one, not two

    await userEvent.click(screen.getByRole('button', { name: 'Open Best Buy' }))
    expect(screen.getByText(/Sponsors H-1B · 39 filings · 5 entry-level tech \(median \$139k\)/)).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Open Tiny Startup' }))
    expect(screen.getByText('No H-1B filings found (FY2026 Q4)')).toBeInTheDocument()
  })

  it('hints whether a company sponsors H-1B while you type its name', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async input => String(input).startsWith('/api/sponsors/')
      ? json({ query: 'Amazon', matchType: 'SIMILAR', dataPeriod: 'FY2026 Q4',
          matches: [{ employerName: 'AMAZON.COM SERVICES LLC', totalFilings: 3601, entryTechFilings: 202, medianEntryWage: 136100 }] })
      : String(input) === '/api/resume' ? json(null, 204) : json([]))
    render(<App />)
    const form = await openAddForm()

    await userEvent.type(within(form).getByLabelText(/Company/), 'Amazon')

    expect(await screen.findByText(
      'Closest match AMAZON.COM SERVICES LLC: sponsors H-1B · 3601 filings, 202 entry-level tech (FY2026 Q4)')).toBeInTheDocument()
    const lookups = vi.mocked(fetch).mock.calls.filter(c => String(c[0]).startsWith('/api/sponsors/'))
    expect(lookups).toHaveLength(1)                       // waited for typing to pause: one request, not six
    expect(String(lookups[0][0])).toBe('/api/sponsors/lookup?company=Amazon')
  })

  it('shows a clear message when the server cannot be reached', async () => {
    vi.spyOn(globalThis, 'fetch').mockRejectedValue(new TypeError('Failed to fetch'))
    render(<App />)
    expect(await screen.findByRole('alert')).toHaveTextContent('Could not reach the server')
  })

  it('searches on the server after typing pauses and shows only the matches', async () => {
    const fetch = mockApi(url => url.includes('/search?')
      ? json([app({ id: 2, company: 'Target', role: 'Data Analyst' })])
      : json([app({ id: 2, company: 'Target', role: 'Data Analyst' }), app({ id: 1 })]))
    render(<App />)
    await screen.findByText('Best Buy')

    await userEvent.type(screen.getByRole('searchbox', { name: 'Search applications' }), 'analysts')

    await screen.findByRole('list', { name: 'Applications' })
    await vi.waitFor(() => expect(screen.queryByText('Best Buy')).not.toBeInTheDocument())
    expect(screen.getByText('Target')).toBeInTheDocument()
    const searches = fetch.mock.calls.filter(([u]) => String(u).includes('/search?'))
    expect(searches).toHaveLength(1)   // debounced: one request, not one per key
    expect(String(searches[0][0])).toContain('q=analysts')
  })

  it('shows how well the resume matches and which skills are missing', async () => {
    mockApi(() => json([app({
      match: { fit: 'STRONG', score: 61, matchedSkills: ['Java'], missingSkills: ['Kubernetes', 'Kafka'] },
    })]))
    render(<App />)

    expect(await screen.findByText('Strong match')).toBeInTheDocument()
    expect(screen.getByText(/missing: Kubernetes, Kafka/)).toBeInTheDocument()
  })

  it('saves the resume and reloads the list so matches update', async () => {
    let lists = 0
    const fetch = mockApi(url => {
      if (url === '/api/resume') return json({ content: 'Java developer', updatedAt: '2026-12-15T10:00:00' })
      if (url === '/api/applications') lists++
      return json([])
    })
    render(<App />)
    await screen.findByText('Start your pipeline')

    await userEvent.type(screen.getByLabelText('Paste your resume as text'), 'Java developer')
    await userEvent.click(screen.getByRole('button', { name: 'Save resume' }))

    expect(await screen.findByText(/^Saved Dec 15/)).toBeInTheDocument()
    const put = fetch.mock.calls.find(([u, i]) => u === '/api/resume' && i?.method === 'PUT')
    expect(JSON.parse(String(put?.[1]?.body))).toEqual({ content: 'Java developer' })
    expect(lists).toBe(2)
  })
})
