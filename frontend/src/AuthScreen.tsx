import { useState, type FormEvent } from 'react'
import { ApiError, auth, type User } from './api'

interface Props {
  onSignedIn: (user: User) => void
}

/** Sign in, or create an account, in one card. */
export function AuthScreen({ onSignedIn }: Props) {
  const [mode, setMode] = useState<'login' | 'register'>('login')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [displayName, setDisplayName] = useState('')
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState('')
  const [busy, setBusy] = useState(false)

  const registering = mode === 'register'

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setErrors({})
    setFormError('')
    setBusy(true)
    try {
      const user = registering
        ? await auth.register(email, password, displayName)
        : await auth.login(email, password)
      onSignedIn(user)
    } catch (err) {
      if (err instanceof ApiError && Object.keys(err.fieldErrors ?? {}).length > 0) {
        setErrors(err.fieldErrors)
      } else {
        setFormError(err instanceof Error ? err.message : 'Something went wrong')
      }
    } finally {
      setBusy(false)
    }
  }

  function switchMode() {
    setMode(registering ? 'login' : 'register')
    setErrors({})
    setFormError('')
  }

  const fieldError = (name: string) =>
    errors[name] && <small className="error" role="alert">{errors[name]}</small>

  return (
    <main className="auth-page">
      <form className="card form auth-card" onSubmit={handleSubmit} noValidate
        aria-label={registering ? 'Create account' : 'Sign in'}>
        <h1>Job Application Tracker</h1>
        <p className="subtitle">{registering ? 'Create your account' : 'Sign in to your applications'}</p>

        {registering && (
          <label className="field">
            <span>Name</span>
            <input value={displayName} onChange={e => setDisplayName(e.target.value)} autoComplete="name" />
            {fieldError('displayName')}
          </label>
        )}
        <label className="field">
          <span>Email</span>
          <input type="email" value={email} onChange={e => setEmail(e.target.value)} autoComplete="email" />
          {fieldError('email')}
        </label>
        <label className="field">
          <span>Password</span>
          <input type="password" value={password} onChange={e => setPassword(e.target.value)}
            autoComplete={registering ? 'new-password' : 'current-password'}
            aria-describedby={registering ? 'password-hint' : undefined} />
          {fieldError('password')}
        </label>
        {registering && !errors.password && (
          <small id="password-hint" className="hint hint-none">At least 8 characters</small>
        )}

        {formError && <p className="error" role="alert">{formError}</p>}
        <button type="submit" disabled={busy}>
          {busy ? 'Please wait…' : registering ? 'Create account' : 'Sign in'}
        </button>
        <button type="button" className="link" onClick={switchMode}>
          {registering ? 'Already have an account? Sign in' : 'New here? Create an account'}
        </button>
      </form>
    </main>
  )
}
