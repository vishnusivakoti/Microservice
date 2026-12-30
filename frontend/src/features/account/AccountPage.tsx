import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import {
  Button,
  Field,
  IconBox,
  LineItem,
  Notice,
  PageHead,
  Skeleton,
  useToast,
} from '../../design/components'
import { useAuth } from '../../auth/context'
import { updateUser } from '../../api/auth'
import { ApiError } from '../../api/client'

function mask(value: string | null | undefined): string {
  if (!value) return '—'
  const v = value.trim()
  if (v.length <= 4) return '••••'
  return `${v.slice(0, 2)}${'•'.repeat(Math.max(v.length - 4, 4))}${v.slice(-2)}`
}

export default function AccountPage() {
  const navigate = useNavigate()
  const toast = useToast()
  const { name, email, user, ready, refreshUser, signOut } = useAuth()
  const [editOpen, setEditOpen] = useState(false)
  const [form, setForm] = useState({ aadhaar: '', pan: '' })
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)
  const [saveError, setSaveError] = useState<string | null>(null)

  const initials = (name ?? 'R').trim().charAt(0).toUpperCase() || 'R'

  async function save(e: React.FormEvent) {
    e.preventDefault()
    const next: Record<string, string> = {}
    if (!/^\d{12}$/.test(form.aadhaar.trim()))
      next.aadhaar = 'Aadhaar must be exactly 12 digits.'
    if (!/^[A-Z]{5}[0-9]{4}[A-Z]{1}$/i.test(form.pan.trim()))
      next.pan = 'PAN must look like ABCDE1234F.'
    setErrors(next)
    if (Object.keys(next).length) return

    setBusy(true)
    setSaveError(null)
    try {
      await updateUser(user!.id, {
        aadhaar: form.aadhaar.trim(),
        pan: form.pan.trim().toUpperCase(),
      })
      await refreshUser()
      setEditOpen(false)
      toast('Profile updated')
    } catch (err) {
      setSaveError(err instanceof ApiError ? err.message : 'Update failed.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="route-page">
      <PageHead
        title="My account"
        sub="Manage your retailer workspace and profile."
        extra={
          <Button kind="secondary" icon="plus" onClick={() => setEditOpen(true)}>
            Edit KYC details
          </Button>
        }
      />

      <div className="grid-main equal">
        <div className="card">
          <div className="row">
            <div
              className="avatar"
              style={{ width: 58, height: 58, fontSize: 24, background: 'var(--blue)' }}
            >
              {initials}
            </div>
            <div>
              <h2>{name ?? 'Retailer'}</h2>
              <p className="sm">{email ?? 'No email on file'}</p>
            </div>
          </div>

          <div style={{ marginTop: 18 }}>
            {ready && !user ? (
              <Notice type="warn">
                Profile details could not be loaded — the session may have expired. Sign in
                again to refresh them.
              </Notice>
            ) : ready && user ? (
              <>
                <LineItem label="Retailer ID">{String(user.id)}</LineItem>
                <LineItem label="Name">{user.name || '—'}</LineItem>
                <LineItem label="Email">{user.email || '—'}</LineItem>
                <LineItem label="Mobile">{user.phoneNumber || '—'}</LineItem>
                <LineItem label="Aadhaar">{mask(user.encryptedAadhaar as string)}</LineItem>
                <LineItem label="PAN">{mask(user.encryptedPan as string)}</LineItem>
                <LineItem label="Role">{user.role || 'USER'}</LineItem>
                <LineItem label="Workspace">Ind1ape</LineItem>
                <LineItem label="Integration mode">BillAvenue BBPS</LineItem>
              </>
            ) : (
              <div className="stack">
                <Skeleton />
                <Skeleton style={{ width: '70%' }} />
                <Skeleton style={{ width: '55%' }} />
              </div>
            )}
          </div>

          <div style={{ marginTop: 20 }}>
            <Button
              kind="secondary full"
              icon="logout"
              onClick={() => {
                signOut()
                navigate('/')
              }}
            >
              Sign out
            </Button>
          </div>
        </div>

        <div className="stack">
          <div className="card">
            <div className="card-head">
              <h2>Design previews</h2>
              <IconBox name="home" />
            </div>
            <div className="stack" style={{ marginTop: 17 }}>
              <Button kind="secondary full" icon="home" onClick={() => navigate('/')}>
                Public landing page
              </Button>
              <Button kind="secondary full" icon="receipt" onClick={() => navigate('/app/bills')}>
                Bill payments
              </Button>
              <Button kind="full" icon="chevron" onClick={() => navigate('/app')}>
                Back to workspace
              </Button>
            </div>
          </div>

          <div className="card">
            <div className="card-head">
              <h2>Security</h2>
              <IconBox name="shield" tone="green" />
            </div>
            <LineItem label="Session storage">Browser local storage</LineItem>
            <LineItem label="Token type">Bearer (JWT)</LineItem>
            <LineItem label="PII display">Masked by default</LineItem>
            <div style={{ marginTop: 14 }}>
              <Notice type="warn">
                KYC values are read from the backend profile service. Changes here are sent
                to the retailer profile endpoint only.
              </Notice>
            </div>
          </div>
        </div>
      </div>

      {editOpen ? (
        <div className="overlay" onMouseDown={(e) => e.target === e.currentTarget && setEditOpen(false)}>
          <section className="modal" role="dialog" aria-modal="true" aria-label="Edit KYC details">
            <div className="modalhead">
              <h2>Edit KYC details</h2>
              <button className="close" onClick={() => setEditOpen(false)} aria-label="Close">
                ×
              </button>
            </div>
            <form className="stack" onSubmit={save} noValidate>
              <Field
                label="Aadhaar number"
                name="aadhaar"
                inputMode="numeric"
                maxLength={12}
                placeholder="12-digit Aadhaar"
                value={form.aadhaar}
                error={errors.aadhaar}
                onChange={(e) =>
                  setForm((f) => ({ ...f, aadhaar: e.target.value.replace(/\D/g, '') }))
                }
              />
              <Field
                label="PAN"
                name="pan"
                maxLength={10}
                placeholder="ABCDE1234F"
                value={form.pan}
                error={errors.pan}
                onChange={(e) =>
                  setForm((f) => ({ ...f, pan: e.target.value.toUpperCase() }))
                }
              />
              {saveError ? <Notice type="warn">{saveError}</Notice> : null}
              <Button kind="full" type="submit" loading={busy}>
                Save changes
              </Button>
              <Button kind="ghost" type="button" onClick={() => setEditOpen(false)}>
                Cancel
              </Button>
            </form>
          </section>
        </div>
      ) : null}
    </div>
  )
}
