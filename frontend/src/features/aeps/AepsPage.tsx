import { useState } from 'react'
import {
  Badge,
  Button,
  Field,
  Icon,
  IconBox,
  Modal,
  Notice,
  PageHead,
  Unavailable,
} from '../../design/components'

/**
 * AEPS — assisted banking.
 *
 * UI is designed end-to-end per the handoff, but NO AEPS APIs exist yet by
 * explicit instruction: every submit path renders an honest "not connected"
 * state instead of pretending to reach a bank.
 */

type Mode = 'Cash Withdrawal' | 'Balance Enquiry' | 'Mini Statement'

const MODES: { name: Mode; icon: 'cash' | 'wallet' | 'receipt'; tone: '' | 'green' | 'purple'; desc: string }[] = [
  { name: 'Cash Withdrawal', icon: 'cash', tone: 'green', desc: 'Dispense cash against Aadhaar auth' },
  { name: 'Balance Enquiry', icon: 'wallet', tone: '', desc: 'Read the customer account balance' },
  { name: 'Mini Statement', icon: 'receipt', tone: 'purple', desc: 'Last few account transactions' },
]

const BANKS = [
  'Select a bank',
  'State Bank of India',
  'Punjab National Bank',
  'Bank of Baroda',
  'Canara Bank',
  'Union Bank of India',
  'India Post Payments Bank',
]

export default function AepsPage() {
  const [mode, setMode] = useState<Mode>('Cash Withdrawal')
  const [bank, setBank] = useState(BANKS[0])
  const [aadhaar, setAadhaar] = useState('')
  const [amount, setAmount] = useState('')
  const [consent, setConsent] = useState(false)
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [deviceOpen, setDeviceOpen] = useState(false)

  const submit = (e: React.FormEvent) => {
    e.preventDefault()
    const next: Record<string, string> = {}
    if (bank === BANKS[0]) next.bank = 'Choose the customer’s bank.'
    if (!/^\d{12}$/.test(aadhaar.replace(/\s/g, '')))
      next.aadhaar = 'Enter a 12-digit Aadhaar number.'
    if (mode === 'Cash Withdrawal' && !(Number(amount) > 0))
      next.amount = 'Enter the amount to withdraw.'
    if (!consent) next.consent = 'Customer consent is required.'
    setErrors(next)
    if (Object.keys(next).length === 0) setDeviceOpen(true)
  }

  return (
    <div className="route-page">
      <PageHead
        title="Assisted banking"
        sub="Aadhaar Enabled Payment System"
        extra={<span className="badge neutral">API not connected</span>}
      />

      <div className="aeps-hero">
        <div>
          <small style={{ color: '#adf0e9', fontWeight: 700 }}>AEPS SERVICES</small>
          <h1>Banking at your counter.</h1>
          <p>Serve customers with cash withdrawal, balance enquiry and mini statements.</p>
        </div>
        <div className="finger">
          <Icon name="fingerprint" />
        </div>
      </div>

      <section className="section">
        <div className="section-head">
          <h2>Select a service</h2>
        </div>
        <div className="grid-main equal">
          {MODES.map((m) => (
            <button
              key={m.name}
              className={`biller ${mode === m.name ? 'active' : ''}`.trim()}
              style={{ background: mode === m.name ? '#f1fbff' : 'white' }}
              onClick={() => setMode(m.name)}
              aria-pressed={mode === m.name}
            >
              <IconBox name={m.icon} tone={m.tone} />
              <span className="grow">
                <strong>{m.name}</strong>
                <small>{m.desc}</small>
              </span>
              <Icon name={mode === m.name ? 'checkcircle' : 'chevron'} />
            </button>
          ))}
        </div>
      </section>

      <section className="section split">
        <div className="card">
          <div className="card-head">
            <h2>{mode}</h2>
            <IconBox name="fingerprint" tone="green" />
          </div>
          <form className="stack" onSubmit={submit} noValidate>
            <div className="field">
              <label htmlFor="aeps-bank">Bank</label>
              <select
                id="aeps-bank"
                value={bank}
                aria-invalid={errors.bank ? true : undefined}
                onChange={(e) => setBank(e.target.value)}
              >
                {BANKS.map((b) => (
                  <option key={b} value={b}>
                    {b}
                  </option>
                ))}
              </select>
              {errors.bank ? (
                <span className="field-error" role="alert">
                  {errors.bank}
                </span>
              ) : null}
            </div>

            <Field
              label="Aadhaar number"
              id="aeps-aadhaar"
              name="aadhaar"
              inputMode="numeric"
              autoComplete="off"
              maxLength={14}
              placeholder="xxxx xxxx xxxx"
              value={aadhaar}
              error={errors.aadhaar}
              onChange={(e) => setAadhaar(e.target.value)}
              hint="Stored only for this session — never sent anywhere yet."
            />

            {mode === 'Cash Withdrawal' ? (
              <Field
                label="Withdrawal amount (₹)"
                name="amount"
                inputMode="numeric"
                placeholder="1000"
                value={amount}
                error={errors.amount}
                onChange={(e) => setAmount(e.target.value.replace(/[^\d]/g, ''))}
                hint="Provider limits apply, typically ₹10,000 per withdrawal."
              />
            ) : null}

            <div className="field">
              <label className="checkbox" style={{ display: 'flex', gap: 9, alignItems: 'flex-start' }}>
                <input
                  type="checkbox"
                  checked={consent}
                  onChange={(e) => setConsent(e.target.checked)}
                  aria-invalid={errors.consent ? true : undefined}
                  style={{ marginTop: 3 }}
                />
                <span>
                  I confirm the customer has consented to Aadhaar-based authentication for
                  this transaction.
                </span>
              </label>
              {errors.consent ? (
                <span className="field-error" role="alert">
                  {errors.consent}
                </span>
              ) : null}
            </div>

            <Notice type="warn">
              AEPS is not connected to a banking switch in this deployment. Submitting shows
              the exact state the interface would reach — no biometric capture and no funds
              movement happens.
            </Notice>

            <Button kind="full" icon="fingerprint" type="submit">
              {mode === 'Cash Withdrawal'
                ? 'Continue to biometric verification'
                : `Continue to ${mode.toLowerCase()}`}
            </Button>
          </form>
        </div>

        <div className="stack">
          <div className="card">
            <div className="card-head">
              <h2>Device status</h2>
              <IconBox name="fingerprint" />
            </div>
            <div className="lineitem">
              <span>Biometric device</span>
              <strong>
                <Badge status="Failed" />
              </strong>
            </div>
            <div className="lineitem">
              <span>Transport</span>
              <strong>Not connected</strong>
            </div>
            <div className="lineitem">
              <span>AEPS switch</span>
              <strong>Not configured</strong>
            </div>
            <div className="lineitem">
              <span>Registration</span>
              <strong>Pending provider onboarding</strong>
            </div>
            <div className="row-actions" style={{ marginTop: 14 }}>
              <Button kind="secondary" icon="link" onClick={() => setDeviceOpen(true)}>
                Device guide
              </Button>
            </div>
          </div>

          <Unavailable title="AEPS APIs not added yet">
            Banking, MNP and recharge endpoints are deliberately deferred. The UI above is
            complete and will start working the moment the AEPS service is wired in.
          </Unavailable>
        </div>
      </section>

      {deviceOpen ? (
        <Modal title="Biometric device guide" onClose={() => setDeviceOpen(false)}>
          <div className="timeline">
            <div className="timeitem">
              <span className="circle">
                <Icon name="check" />
              </span>
              <div>
                <strong>1. Register the device</strong>
                <small>The device serial must be registered with your AEPS provider.</small>
              </div>
            </div>
            <div className="timeitem">
              <span className="circle">
                <Icon name="link" />
              </span>
              <div>
                <strong>2. Connect the RD service</strong>
                <small>Install the certified registered-device service on this machine.</small>
              </div>
            </div>
            <div className="timeitem">
              <span className="circle">
                <Icon name="fingerprint" />
              </span>
              <div>
                <strong>3. Capture the consented fingerprint</strong>
                <small>Only after the customer verbally confirms consent.</small>
              </div>
            </div>
            <div className="timeitem">
              <span className="circle">
                <Icon name="clock" />
              </span>
              <div>
                <strong>4. Wait for switch confirmation</strong>
                <small>Never retry an AEPS request without checking status first.</small>
              </div>
            </div>
          </div>
          <div className="stack" style={{ marginTop: 16 }}>
            <Notice type="warn">
              Do not enter a real Aadhaar number in this build — nothing is transmitted, but
              the field is a prototype only.
            </Notice>
            <Button kind="full" onClick={() => setDeviceOpen(false)}>
              Close
            </Button>
          </div>
        </Modal>
      ) : null}
    </div>
  )
}
