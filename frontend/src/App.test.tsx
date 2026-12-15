import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import App from './App'

const USER = { id: 1, email: 'pukar@example.com', displayName: 'Pukar' }

function json(body: unknown, status = 200) {
  return new Response(status === 204 ? null : JSON.stringify(body), {
    status, headers: { 'Content-Type': 'application/json' },
  })
}

type Handler = (url: string, init?: RequestInit) => Response | undefined

/** Fake back end: tests handle the routes they care about; everything else gets a sensible default. */
function mockServer(handler: Handler) {
  return vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
    const url = String(input)
    return handler(url, init)
      ?? (url === '/api/auth/me' ? json({ authenticated: false, user: null })
        : url.startsWith('/api/sponsors/') ? json({ query: '', matchType: 'NONE', matches: [], dataPeriod: 'FY2026 Q4' })
          : url === '/api/resume' ? new Response(null, { status: 204 })
            : json([]))
  })
}

afterEach(() => {
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT'
})

describe('Signing in', () => {
  it('shows the sign-in screen when there is no session', async () => {
    mockServer(() => undefined)
    render(<App />)
    expect(await screen.findByRole('form', { name: 'Sign in' })).toBeInTheDocument()
  })

  it('opens the tracker straight away when already signed in', async () => {
    mockServer(url => (url === '/api/auth/me' ? json({ authenticated: true, user: USER }) : undefined))
    render(<App />)
    expect(await screen.findByText('Pukar')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Sign out' })).toBeInTheDocument()
  })

  it('signs in and sends the CSRF token from the cookie', async () => {
    document.cookie = 'XSRF-TOKEN=test-token-123'
    const fetch = mockServer((url, init) =>
      url === '/api/auth/login' && init?.method === 'POST' ? json(USER) : undefined)
    render(<App />)

    await userEvent.type(await screen.findByLabelText('Email'), 'pukar@example.com')
    await userEvent.type(screen.getByLabelText('Password'), 'correct-horse-1')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('button', { name: 'Sign out' })).toBeInTheDocument()
    const login = fetch.mock.calls.find(c => c[0] === '/api/auth/login')!
    expect((login[1]!.headers as Record<string, string>)['X-XSRF-TOKEN']).toBe('test-token-123')
  })

  it('shows the server’s message for a wrong password', async () => {
    mockServer(url => (url === '/api/auth/login'
      ? json({ status: 401, detail: 'Email or password is incorrect' }, 401) : undefined))
    render(<App />)

    await userEvent.type(await screen.findByLabelText('Email'), 'pukar@example.com')
    await userEvent.type(screen.getByLabelText('Password'), 'wrong-pass')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Email or password is incorrect')
    expect(screen.queryByRole('button', { name: 'Sign out' })).not.toBeInTheDocument()
  })

  it('shows field errors when creating an account', async () => {
    mockServer(url => (url === '/api/auth/register'
      ? json({ detail: 'Validation failed', errors: { password: 'must be 8 to 72 characters' } }, 400) : undefined))
    render(<App />)

    await userEvent.click(await screen.findByRole('button', { name: 'New here? Create an account' }))
    await userEvent.type(screen.getByLabelText('Name'), 'Pukar')
    await userEvent.type(screen.getByLabelText('Email'), 'pukar@example.com')
    await userEvent.type(screen.getByLabelText('Password'), 'short')
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('must be 8 to 72 characters')
  })

  it('signing out returns to the sign-in screen', async () => {
    const fetch = mockServer((url, init) => {
      if (url === '/api/auth/me') return json({ authenticated: true, user: USER })
      if (url === '/api/auth/logout' && init?.method === 'POST') return json(null, 204)
      return undefined
    })
    render(<App />)

    await userEvent.click(await screen.findByRole('button', { name: 'Sign out' }))

    expect(await screen.findByRole('form', { name: 'Sign in' })).toBeInTheDocument()
    expect(fetch.mock.calls.some(c => c[0] === '/api/auth/logout')).toBe(true)
  })

  it('can sign in again right after signing out (regression test for QA BUG-002)', async () => {
    let signedIn = true
    const fetch = mockServer((url, init) => {
      if (url === '/api/auth/me') {
        document.cookie = 'XSRF-TOKEN=fresh-token'                 // a GET issues a new token
        return json(signedIn ? { authenticated: true, user: USER } : { authenticated: false, user: null })
      }
      if (url === '/api/auth/logout') {
        signedIn = false
        document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT'   // server deletes it
        return json(null, 204)
      }
      if (url === '/api/auth/login') {
        const token = (init?.headers as Record<string, string> | undefined)?.['X-XSRF-TOKEN']
        return token === 'fresh-token' ? json(USER) : json({ detail: 'Forbidden' }, 403)
      }
      return undefined
    })
    render(<App />)

    await userEvent.click(await screen.findByRole('button', { name: 'Sign out' }))
    await userEvent.type(await screen.findByLabelText('Email'), 'pukar@example.com')
    await userEvent.type(screen.getByLabelText('Password'), 'correct-horse-1')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('button', { name: 'Sign out' })).toBeInTheDocument()
    expect(fetch.mock.calls.filter(c => c[0] === '/api/auth/me').length).toBeGreaterThanOrEqual(2)
  })

  it('goes back to sign-in if the session expires while using the app', async () => {
    mockServer(url => {
      if (url === '/api/auth/me') return json({ authenticated: true, user: USER })
      if (url === '/api/applications') return json({ status: 401 }, 401)
      return undefined
    })
    render(<App />)
    expect(await screen.findByRole('form', { name: 'Sign in' })).toBeInTheDocument()
  })
})
