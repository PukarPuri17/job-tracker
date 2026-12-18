import { useState, type FormEvent } from 'react'
import { ApiError, auth, type User } from './api'
import { friendlyError } from './format'
import { Mark } from './icons'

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
        setErrors(Object.fromEntries(Object.entries(err.fieldErrors).map(([f, m]) => [f, friendlyError(f, m)])))
      } else {
        setFormError(err instanceof Error ? err.message : 'Something went wrong. Try again.')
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
    errors[name] && <small id={`${name}-error`} className="error" role="alert">{errors[name]}</small>
  const described = (name: string, hint?: string) => ({
    'aria-invalid': errors[name] ? true : undefined,
    'aria-describedby': [errors[name] && `${name}-error`, hint].filter(Boolean).join(' ') || undefined,
  })

  return (
    <main className="auth-page">
      <div className="auth-intro">
        <div className="brand"><Mark size={28} /><span className="brand-name">Job Application Tracker</span></div>
        <p>Track every application from saved to offer, and see how well your resume fits each posting before you apply.</p>
      </div>
      <form className="card form auth-card" onSubmit={handleSubmit} noValidate
        aria-label={registering ? 'Create account' : 'Sign in'}>
        <h1>{registering ? 'Create your account' : 'Sign in'}</h1>

        {registering && (
          <div className="field">
            <label className="label" htmlFor="auth-name">Name</label>
            <input id="auth-name" value={displayName} onChange={e => setDisplayName(e.target.value)}
              autoComplete="name" {...described('displayName')} />
            {fieldError('displayName')}
          </div>
        )}
        <div className="field">
          <label className="label" htmlFor="auth-email">Email</label>
          <input id="auth-email" type="email" value={email} onChange={e => setEmail(e.target.value)}
            autoComplete="email" {...described('email')} />
          {fieldError('email')}
        </div>
        <div className="field">
          <label className="label" htmlFor="auth-password">Password</label>
          <input id="auth-password" type="password" value={password} onChange={e => setPassword(e.target.value)}
            autoComplete={registering ? 'new-password' : 'current-password'}
            {...described('password', registering ? 'password-hint' : undefined)} />
          {fieldError('password')}
          {registering && !errors.password && <small id="password-hint" className="hint">At least 8 characters</small>}
        </div>

        {formError && <p className="error" role="alert">{formError}</p>}
        <button type="submit" className="btn btn-primary btn-block" disabled={busy}>
          {busy ? 'Please wait…' : registering ? 'Create account' : 'Sign in'}
        </button>
        <p className="switch">
          {registering ? 'Already have an account?' : 'New here?'}{' '}
          <button type="button" className="link" onClick={switchMode}>
            {registering ? 'Sign in' : 'Create an account'}
          </button>
        </p>
      </form>
    </main>
  )
}
