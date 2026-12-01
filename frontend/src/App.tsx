import { useEffect, useState } from 'react'
import { auth, setUnauthorizedHandler, type User } from './api'
import { AuthScreen } from './AuthScreen'
import { Tracker } from './Tracker'

type Session = { state: 'checking' } | { state: 'signed-out' } | { state: 'signed-in'; user: User }

/** Checks the session once, then shows either the sign-in screen or the tracker. */
export default function App() {
  const [session, setSession] = useState<Session>({ state: 'checking' })
  const [serverDown, setServerDown] = useState(false)

  useEffect(() => {
    let cancelled = false
    // If the session expires while using the app, go back to the sign-in screen.
    setUnauthorizedHandler(() => setSession({ state: 'signed-out' }))
    auth.me()
      .then(me => { if (!cancelled) setSession(me.authenticated && me.user ? { state: 'signed-in', user: me.user } : { state: 'signed-out' }) })
      .catch(() => { if (!cancelled) { setServerDown(true); setSession({ state: 'signed-out' }) } })
    return () => { cancelled = true }
  }, [])

  async function handleLogout() {
    try {
      await auth.logout()
    } finally {
      setSession({ state: 'signed-out' })
    }
  }

  if (session.state === 'checking') {
    return <main className="auth-page"><p className="empty">Loading…</p></main>
  }
  if (session.state === 'signed-out') {
    return (
      <>
        {serverDown && <p className="error banner center" role="alert">Could not reach the server. Is the back end running?</p>}
        <AuthScreen onSignedIn={user => { setServerDown(false); setSession({ state: 'signed-in', user }) }} />
      </>
    )
  }
  return <Tracker user={session.user} onLogout={handleLogout} />
}
