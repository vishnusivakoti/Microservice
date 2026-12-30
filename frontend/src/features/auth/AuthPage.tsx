import { useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import {
  BrandMark,
  BrandWord,
  Button,
  Field,
  Icon,
  IconBox,
  Notice,
  PasswordField,
  useToast,
} from '../../design/components'
import { useAuth } from '../../auth/context'
import { ApiError } from '../../api/client'

type Mode = 'signin' | 'signup'

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

export default function AuthPage({ mode = 'signin' }: { mode?: Mode }) {
  const navigate = useNavigate()
  const location = useLocation()
  const toast = useToast()
  const { signIn, signUp } = useAuth()

  const [tab, setTab] = useState<Mode>(mode)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [errors, setErrors] = useState<Record<string, string>>({})

  const [signin, setSignin] = useState({ email: '', password: '' })
  const [signup, setSignup] = useState({
    name: '',
    email: '',
    phoneNumber: '',
    password: '',
    aadhaar: '',
    pan: '',
  })

  const returnTo =
    (location.state as { returnTo?: string } | null)?.returnTo ?? '/app'

  function switchTab(next: Mode) {
    setTab(next)
    setError(null)
    setErrors({})
    navigate(next === 'signup' ? '/register' : '/login', { replace: true })
  }

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    setError(null)
    const next: Record<string, string> = {}

    if (tab === 'signin') {
      if (!EMAIL_RE.test(signin.email.trim())) next.email = 'Enter a valid email address.'
      if (!signin.password) next.password = 'Password is required.'
      setErrors(next)
      if (Object.keys(next).length) return
      setBusy(true)
      try {
        await signIn(signin.email.trim(), signin.password)
        toast('Welcome back')
        navigate(returnTo, { replace: true })
      } catch (err) {
        setError(err instanceof ApiError ? err.message : 'Sign in failed.')
      } finally {
        setBusy(false)
      }
      return
    }

    if (!signup.name.trim()) next.name = 'Name is required.'
    if (!EMAIL_RE.test(signup.email.trim())) next.email = 'Enter a valid email address.'
    if (!/^[6-9]\d{9}$/.test(signup.phoneNumber.trim()))
      next.phoneNumber = 'Enter a valid 10-digit mobile number.'
    if (signup.password.length < 8)
      next.password = 'Password must be at least 8 characters.'
    if (!/^\d{12}$/.test(signup.aadhaar.trim()))
      next.aadhaar = 'Aadhaar must be exactly 12 digits.'
    if (!/^[A-Z]{5}[0-9]{4}[A-Z]{1}$/.test(signup.pan.trim().toUpperCase()))
      next.pan = 'PAN must look like ABCDE1234F.'
    setErrors(next)
    if (Object.keys(next).length) return

    setBusy(true)
    try {
      await signUp({
        name: signup.name.trim(),
        email: signup.email.trim(),
        phoneNumber: signup.phoneNumber.trim(),
        password: signup.password,
        aadhaar: signup.aadhaar.trim(),
        pan: signup.pan.trim().toUpperCase(),
      })
      toast('Account created — welcome to Ind1ape')
      navigate('/app', { replace: true })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Registration failed.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="auth">
      <div className="auth-art">
        <button className="brand" onClick={() => navigate('/')} aria-label="Ind1ape home">
          <BrandMark />
          <span>
            <BrandWord />
          </span>
        </button>
        <h1>Powering payments, one retailer at a time.</h1>
        <p>
          Manage BBPS, assisted banking and wallet operations in one place.
        </p>
        <div className="row">
          <IconBox name="shield" />
          <strong>Secure, purpose-built retailer experience</strong>
        </div>
        <div className="row">
          <IconBox name="fingerprint" />
          <strong>Biometric and bill-payment workflows</strong>
        </div>
      </div>

      <div className="auth-form">
        <div className="auth-inner">
          <div className="mobile-brand">
            <button
              className="brand"
              onClick={() => navigate('/')}
              aria-label="Ind1ape home"
            >
              <BrandMark />
              <span>
                <BrandWord />
              </span>
            </button>
          </div>

          <h1>{tab === 'signin' ? 'Welcome back' : 'Become a retailer'}</h1>
          <p>
            {tab === 'signin'
              ? 'Sign in to your retailer workspace.'
              : 'Register your retail counter to start accepting payments.'}
          </p>

          <div className="pills">
            <button
              className={`pill ${tab === 'signin' ? 'active' : ''}`.trim()}
              onClick={() => switchTab('signin')}
            >
              Sign in
            </button>
            <button
              className={`pill ${tab === 'signup' ? 'active' : ''}`.trim()}
              onClick={() => switchTab('signup')}
            >
              Sign up
            </button>
          </div>

          {error ? <Notice type="warn">{error}</Notice> : null}

          <form className="stack" onSubmit={submit} noValidate>
            {tab === 'signup' ? (
              <Field
                label="Full name"
                name="name"
                autoComplete="name"
                placeholder="Your name"
                value={signup.name}
                error={errors.name}
                onChange={(e) => setSignup((s) => ({ ...s, name: e.target.value }))}
              />
            ) : null}

            <Field
              label="Email address"
              name="email"
              type="email"
              autoComplete="email"
              placeholder="retailer@example.com"
              value={tab === 'signin' ? signin.email : signup.email}
              error={errors.email}
              onChange={(e) =>
                tab === 'signin'
                  ? setSignin((s) => ({ ...s, email: e.target.value }))
                  : setSignup((s) => ({ ...s, email: e.target.value }))
              }
            />

            {tab === 'signup' ? (
              <Field
                label="Mobile number"
                name="phoneNumber"
                inputMode="numeric"
                autoComplete="tel"
                placeholder="98xxxxxxxx"
                value={signup.phoneNumber}
                error={errors.phoneNumber}
                onChange={(e) =>
                  setSignup((s) => ({
                    ...s,
                    phoneNumber: e.target.value.replace(/\D/g, '').slice(0, 10),
                  }))
                }
              />
            ) : null}

            <PasswordField
              label="Password"
              name="password"
              autoComplete={tab === 'signin' ? 'current-password' : 'new-password'}
              placeholder={tab === 'signin' ? 'Your password' : 'At least 8 characters'}
              value={tab === 'signin' ? signin.password : signup.password}
              error={errors.password}
              onChange={(e) =>
                tab === 'signin'
                  ? setSignin((s) => ({ ...s, password: e.target.value }))
                  : setSignup((s) => ({ ...s, password: e.target.value }))
              }
            />

            {tab === 'signup' ? (
              <>
                <Field
                  label="Aadhaar number"
                  name="aadhaar"
                  inputMode="numeric"
                  maxLength={12}
                  placeholder="12-digit Aadhaar"
                  value={signup.aadhaar}
                  error={errors.aadhaar}
                  onChange={(e) =>
                    setSignup((s) => ({
                      ...s,
                      aadhaar: e.target.value.replace(/\D/g, '').slice(0, 12),
                    }))
                  }
                />
                <Field
                  label="PAN"
                  name="pan"
                  maxLength={10}
                  placeholder="ABCDE1234F"
                  value={signup.pan}
                  error={errors.pan}
                  onChange={(e) =>
                    setSignup((s) => ({
                      ...s,
                      pan: e.target.value.toUpperCase().slice(0, 10),
                    }))
                  }
                />
              </>
            ) : null}

            <Button kind="full" type="submit" loading={busy}>
              {tab === 'signin' ? 'Enter workspace' : 'Create retailer account'}
            </Button>

            <button
              type="button"
              className="link"
              style={{ margin: '0 auto' }}
              onClick={() => navigate('/')}
            >
              <Icon name="home" /> Return to home
            </button>
          </form>
        </div>
      </div>
    </div>
  )
}
