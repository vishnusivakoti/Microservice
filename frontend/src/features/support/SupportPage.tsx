import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import {
  Button,
  Field,
  Icon,
  IconBox,
  Notice,
  PageHead,
  SelectField,
} from '../../design/components'
import { useFetch } from '../../lib/useFetch'
import { dateInputValue } from '../../lib/dates'
import { registerComplaint, fetchDispositions } from '../../api/complaints'
import { ApiError } from '../../api/client'
import type { ComplaintRegistrationResponse } from '../../api/types'

const TYPES = ['Transaction', 'Service', 'Wallet', 'AEPS']

export default function SupportPage() {
  const navigate = useNavigate()
  const dispositions = useFetch(fetchDispositions, [])

  const today = dateInputValue()
  const [form, setForm] = useState({
    complaintType: TYPES[0],
    mobile: '',
    from: today,
    to: today,
    txnRefId: '',
    description: '',
    disposition: '',
  })
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)
  const [result, setResult] = useState<ComplaintRegistrationResponse | null>(null)
  const [failure, setFailure] = useState<string | null>(null)

  const set = (k: keyof typeof form, v: string) => setForm((f) => ({ ...f, [k]: v }))

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    const next: Record<string, string> = {}
    if (!/^[6-9]\d{9}$/.test(form.mobile.trim()))
      next.mobile = 'Enter a valid 10-digit mobile number.'
    if (!form.txnRefId.trim()) next.txnRefId = 'Transaction reference is required.'
    if (!form.description.trim() || form.description.trim().length < 10)
      next.description = 'Describe the issue in at least 10 characters.'
    if (!form.disposition) next.disposition = 'Choose a disposition.'
    if (!form.from || !form.to || form.to < form.from)
      next.to = 'To date must be on or after the from date.'
    setErrors(next)
    if (Object.keys(next).length) return

    setBusy(true)
    setFailure(null)
    setResult(null)
    try {
      const res = await registerComplaint({
        complaintType: form.complaintType,
        participationType: 'CU',
        txnRefId: form.txnRefId.trim(),
        complaintDesc: form.description.trim(),
        complaintDisposition: form.disposition,
        customerMobile: form.mobile.trim(),
        fromDate: form.from,
        toDate: form.to,
      })
      setResult(res)
    } catch (err) {
      setFailure(err instanceof ApiError ? err.message : 'Complaint could not be registered.')
    } finally {
      setBusy(false)
    }
  }

  const options = (dispositions.data ?? []).map((d) => ({
    value: d.name,
    label: d.parentDisposition ? `${d.name} — ${d.parentDisposition}` : d.name,
  }))

  return (
    <div className="route-page">
      <PageHead
        title="Register a complaint"
        sub="Submit transaction questions and track their resolution."
        extra={
          <Button kind="secondary" icon="ticket" onClick={() => navigate('/app/tickets')}>
            Track tickets
          </Button>
        }
      />

      <div className="split">
        <div className="card">
          <div className="card-head">
            <h2>Complaint details</h2>
            <IconBox name="headset" />
          </div>

          {result ? (
            <div>
              <Notice>Complaint registered successfully.</Notice>
              <div className="card" style={{ background: '#f7fbfd', boxShadow: 'none', marginTop: 14 }}>
                <div className="lineitem">
                  <span>Complaint ID</span>
                  <strong>{result.complaintId || '—'}</strong>
                </div>
                <div className="lineitem">
                  <span>Assigned to</span>
                  <strong>{result.complaintAssigned || '—'}</strong>
                </div>
                <div className="lineitem">
                  <span>Response</span>
                  <strong>{result.responseReason || '—'}</strong>
                </div>
              </div>
              <div className="stack" style={{ marginTop: 16 }}>
                <Button
                  kind="full"
                  icon="ticket"
                  onClick={() => navigate('/app/tickets', { state: { id: result.complaintId } })}
                >
                  Track this complaint
                </Button>
                <Button
                  kind="secondary full"
                  onClick={() => {
                    setResult(null)
                    setForm((f) => ({ ...f, txnRefId: '', description: '' }))
                  }}
                >
                  Register another
                </Button>
              </div>
            </div>
          ) : (
            <form className="form-grid" onSubmit={submit} noValidate>
              <SelectField
                label="Complaint type"
                value={form.complaintType}
                onChange={(e) => set('complaintType', e.target.value)}
                options={TYPES.map((t) => ({ value: t, label: t }))}
              />
              <Field
                label="Customer mobile"
                name="mobile"
                inputMode="numeric"
                placeholder="98xxxxxxxx"
                value={form.mobile}
                error={errors.mobile}
                onChange={(e) => set('mobile', e.target.value)}
              />
              <Field
                label="From date"
                type="date"
                value={form.from}
                onChange={(e) => set('from', e.target.value)}
              />
              <Field
                label="To date"
                type="date"
                value={form.to}
                error={errors.to}
                onChange={(e) => set('to', e.target.value)}
              />

              <div className="fullrow">
                <Field
                  label="B-Connect / transaction reference"
                  name="txnRefId"
                  placeholder="Transaction reference from the receipt"
                  value={form.txnRefId}
                  error={errors.txnRefId}
                  onChange={(e) => set('txnRefId', e.target.value)}
                />
              </div>

              <div className="fullrow field">
                <label htmlFor="complaint-desc">Complaint description</label>
                <textarea
                  id="complaint-desc"
                  rows={5}
                  placeholder="Describe what happened, including the amount and time…"
                  value={form.description}
                  aria-invalid={errors.description ? true : undefined}
                  aria-describedby={errors.description ? 'complaint-desc-error' : undefined}
                  onChange={(e) => set('description', e.target.value)}
                />
                {errors.description ? (
                  <span className="field-error" id="complaint-desc-error" role="alert">
                    {errors.description}
                  </span>
                ) : null}
              </div>

              <div className="fullrow">
                {dispositions.loading ? (
                  <p className="muted">Loading complaint dispositions…</p>
                ) : dispositions.error ? (
                  <Notice type="warn">
                    Dispositions unavailable: {dispositions.error.message}. Try again shortly.
                  </Notice>
                ) : (
                  <SelectField
                    label="Complaint disposition"
                    value={form.disposition}
                    error={errors.disposition}
                    onChange={(e) => set('disposition', e.target.value)}
                    options={[{ value: '', label: 'Select a disposition…' }, ...options]}
                  />
                )}
              </div>

              {failure ? (
                <div className="fullrow">
                  <Notice type="warn">{failure}</Notice>
                </div>
              ) : null}

              <div className="fullrow">
                <Button kind="full" icon="headset" type="submit" loading={busy}>
                  Register complaint
                </Button>
              </div>
            </form>
          )}
        </div>

        <div className="stack">
          <div className="card">
            <div className="card-head">
              <h2>Need help?</h2>
              <IconBox name="headset" tone="green" />
            </div>
            <p className="muted" style={{ fontSize: 14 }}>
              For a pending payment, check the transaction status before attempting another
              payment.
            </p>
            <div style={{ marginTop: 16 }}>
              <Button
                kind="secondary full"
                icon="swap"
                onClick={() => navigate('/app/transactions')}
              >
                View transactions
              </Button>
            </div>
          </div>

          <div className="card">
            <div className="card-head">
              <h2>Before you file</h2>
              <IconBox name="info" />
            </div>
            <div className="timeline">
              <div className="timeitem">
                <span className="circle">
                  <Icon name="search" />
                </span>
                <div>
                  <strong>Check status first</strong>
                  <small>Many “missing” payments settle within minutes.</small>
                </div>
              </div>
              <div className="timeitem">
                <span className="circle">
                  <Icon name="receipt" />
                </span>
                <div>
                  <strong>Keep the reference</strong>
                  <small>The txn reference from the receipt speeds up resolution.</small>
                </div>
              </div>
            </div>
          </div>

          <Notice type="warn">
            Complaints go straight to the BillAvenue complaint API. Use real details only.
          </Notice>
        </div>
      </div>
    </div>
  )
}
