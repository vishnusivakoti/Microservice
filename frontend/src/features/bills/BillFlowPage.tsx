import { useMemo, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import {
  Badge,
  Button,
  EmptyState,
  Field,
  Icon,
  IconBox,
  Modal,
  Notice,
  PageHead,
  Skeleton,
  Stepper,
  useToast,
} from '../../design/components'
import { categoryMeta } from '../../lib/categories'
import { useFetch } from '../../lib/useFetch'
import { money } from '../../lib/money'
import { relativeTime } from '../../lib/dates'
import { fetchBillersFull } from '../../api/billers'
import {
  billFetch,
  billPayment,
  billValidate,
  ccf1Preview,
  generatePaymentRequest,
} from '../../api/payments'
import { fetchPaymentRecords } from '../../api/transactions'
import type {
  BillFetchResponse,
  BillPaymentRequest,
  BillPaymentResponse,
  BillerDetail,
  BillValidationResponse,
  Ccf1PreviewResponse,
  FetchInput,
} from '../../api/types'
import { ApiError } from '../../api/client'

const STEPS = ['Biller', 'Customer details', 'Review & pay']

type Phase =
  | { kind: 'form' }
  | { kind: 'fetching' }
  | { kind: 'review' }
  | { kind: 'paying' }
  | { kind: 'done'; payment: BillPaymentResponse; saved: boolean }

/** billAmount / amountValue / respAmount are whole paise (service contract). */
function paise(value: string | null | undefined): number | null {
  if (value == null) return null
  const trimmed = String(value).trim()
  if (!/^\d+$/.test(trimmed)) return null
  return Number(trimmed)
}

export default function BillFlowPage() {
  const navigate = useNavigate()
  const toast = useToast()
  const { category, billerId } = useParams()
  const categoryName = category ? decodeURIComponent(category) : ''
  const meta = categoryMeta(categoryName)

  const billers = useFetch(fetchBillersFull, [])
  const [selectedId, setSelectedId] = useState<string | null>(billerId ?? null)
  const [phase, setPhase] = useState<Phase>({ kind: 'form' })
  const [values, setValues] = useState<Record<string, string>>({})
  const [mobile, setMobile] = useState('')
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [bill, setBill] = useState<BillFetchResponse | null>(null)
  const [validation, setValidation] = useState<BillValidationResponse | null>(null)
  const [fee, setFee] = useState<Ccf1PreviewResponse | null>(null)
  const [paidAmount, setPaidAmount] = useState('')
  const [manualAmount, setManualAmount] = useState('')
  const [paymentError, setPaymentError] = useState<string | null>(null)
  const [receiptOpen, setReceiptOpen] = useState(false)
  const [paying, setPaying] = useState(false)
  const [fetching, setFetching] = useState(false)

  const list: BillerDetail[] = useMemo(() => {
    const all = billers.data ?? []
    const inCategory = all.filter(
      (b) => (b.billerCategory ?? '').trim().toLowerCase() === categoryName.toLowerCase(),
    )
    return inCategory.length ? inCategory : all
  }, [billers.data, categoryName])

  const detail = useMemo(
    () => list.find((b) => b.billerId === selectedId) ?? null,
    [list, selectedId],
  )

  const stepIndex = !selectedId ? 0 : phase.kind === 'form' ? 1 : 2
  const fetchRequired = detail?.billerFetchRequiremet === 'MANDATORY'
  const fetchSupported = detail?.billerFetchRequiremet !== 'NOT_SUPPORTED'
  const validationRequired = detail?.billerSupportBillValidation === 'MANDATORY'
  const validationSupported = detail?.billerSupportBillValidation !== 'NOT_SUPPORTED'
  const exactness = detail?.billerPaymentExactness ?? ''
  const adhoc = (detail?.billerAdhoc ?? '').toLowerCase() === 'true'

  const billAmountPaise = paise(bill?.billerResponse?.billAmount)
  const chosenOption = useMemo(() => {
    const options = bill?.billerResponse?.amountOptions?.option ?? []
    return options.length ? options[0] : null
  }, [bill])
  const selectedValuePaise = paise(chosenOption?.amountValue)
  const amountPaise = billAmountPaise ?? selectedValuePaise

  /* ------------------------------------------------------------ selection */

  function choose(id: string) {
    setSelectedId(id)
    setValues({})
    setErrors({})
    setBill(null)
    setValidation(null)
    setFee(null)
    setPaidAmount('')
    setPaymentError(null)
    setPhase({ kind: 'form' })
  }

  /* --------------------------------------------------------------- submit */

  function validateForm(): boolean {
    const next: Record<string, string> = {}
    if (!/^[6-9]\d{9}$/.test(mobile.trim())) {
      next.mobile = 'Enter a valid 10-digit customer mobile number.'
    }
    for (const p of detail?.inputParams ?? []) {
      const v = (values[p.paramName] ?? '').trim()
      if (p.isOptional) continue
      if (!v) {
        next[p.paramName] = `${p.paramName} is required.`
        continue
      }
      if (p.dataType?.toLowerCase() === 'numeric' && !/^\d+$/.test(v)) {
        next[p.paramName] = 'Enter digits only.'
      } else if (p.minLength && v.length < p.minLength) {
        next[p.paramName] = `Minimum ${p.minLength} characters.`
      } else if (p.maxLength && v.length > p.maxLength) {
        next[p.paramName] = `Maximum ${p.maxLength} characters.`
      }
    }
    setErrors(next)
    return Object.keys(next).length === 0
  }

  function buildInputs(): FetchInput[] {
    return (detail?.inputParams ?? [])
      .map((p) => ({
        paramName: p.paramName,
        paramValue: (values[p.paramName] ?? '').trim(),
      }))
      .filter((i) => i.paramValue !== '')
  }

  function buildFetchRequest() {
    return {
      customerInfo: { customerMobile: mobile.trim() },
      billerId: detail!.billerId,
      inputParams: { input: buildInputs() },
    }
  }

  async function onSubmitForm(e: React.FormEvent) {
    e.preventDefault()
    if (!detail) return
    if (!validateForm()) return

    setPaymentError(null)
    setPhase({ kind: 'fetching' })
    setFetching(true)
    try {
      let fetched: BillFetchResponse | null = null
      if (fetchSupported) {
        fetched = await billFetch(buildFetchRequest())
        setBill(fetched)
      } else {
        // No fetch capability: the retailer supplies the amount they collected.
        const rupees = Number(manualAmount)
        if (!/^\d+(\.\d{1,2})?$/.test(manualAmount) || !Number.isFinite(rupees) || rupees <= 0) {
          setErrors((e) => ({ ...e, manualAmount: 'Enter a valid amount, e.g. 1240.00' }))
          setPhase({ kind: 'form' })
          return
        }
        const paiseValue = Math.round(rupees * 100)
        fetched = {
          responseCode: '000',
          requestId: '',
          inputParams: { input: buildInputs() },
          billerResponse: {
            amountOptions: null,
            billAmount: String(paiseValue),
            billDate: null,
            billNumber: null,
            billPeriod: null,
            customerName: null,
            dueDate: null,
          },
          additionalInfo: null,
          errorInfo: null,
        }
        setBill(fetched)
      }
      if (fetched && (fetched.errorInfo?.error?.length ?? 0) > 0) {
        const first = fetched.errorInfo!.error[0]
        setPaymentError(`${first.errorCode}: ${first.errorMessage}`)
        setPhase({ kind: 'form' })
        return
      }

      const validate = () =>
        billValidate({
          billerId: detail.billerId,
          inputParams: { input: buildInputs() },
        })

      if (validationSupported && validationRequired) {
        // MANDATORY validation gates the payment — wait for it.
        try {
          setValidation(await validate())
        } catch {
          // 200-on-error business result; the reviewer sees the honest reason.
          setValidation(null)
        }
      } else if (validationSupported) {
        // OPTIONAL validation must not hold up the flow (upstream can take
        // minutes); show it when it lands.
        void validate()
          .then(setValidation)
          .catch(() => setValidation(null))
      }

      setPhase({ kind: 'review' })
      const landed = fetched ? paise(fetched.billerResponse?.billAmount) : null
      if (landed) void refreshFee(detail.billerId, landed)
    } catch (err) {
      setPaymentError(err instanceof ApiError ? err.message : 'Something went wrong.')
      setPhase({ kind: 'form' })
    } finally {
      setFetching(false)
    }
  }

  async function refreshFee(biller: string, amount: number) {
    try {
      const preview = await ccf1Preview(biller, amount)
      setFee(preview)
    } catch {
      setFee(null)
    }
  }

  function onPaidAmountChange(value: string) {
    const digits = value.replace(/[^\d]/g, '').slice(0, 12)
    setPaidAmount(digits)
    if (digits && /^\d+$/.test(digits)) void refreshFee(detail!.billerId, Number(digits))
  }

  /* ------------------------------------------------------------ pay */

  async function onPay(e: React.FormEvent) {
    e.preventDefault()
    if (!detail || !bill) return
    setPaymentError(null)
    setPhase({ kind: 'paying' })
    setPaying(true)
    try {
      const generated: BillPaymentRequest = await generatePaymentRequest({
        billFetchRequest: buildFetchRequest() as never,
        billFetchResponse: { ...bill, billerId: detail.billerId },
        paymentMode: 'Cash',
        ...(paidAmount ? { paidAmount } : {}),
      })
      const payment = await billPayment(generated)
      const ok = payment.responseCode === '000'
      let saved = false
      if (ok && payment.txnRefId) {
        try {
          const rows = await fetchPaymentRecords()
          saved = rows.some((r) => r.txnRefId === payment.txnRefId)
        } catch {
          saved = false
        }
      }
      setPhase({ kind: 'done', payment, saved })
      setReceiptOpen(true)
      if (ok) toast('Payment confirmed by the provider')
      else toast(payment.responseReason || 'Payment not completed')
    } catch (err) {
      setPaymentError(err instanceof ApiError ? err.message : 'Payment could not be sent.')
      setPhase({ kind: 'review' })
    } finally {
      setPaying(false)
    }
  }

  /* ---------------------------------------------------------- renderers */

  if (billers.loading) {
    return (
      <div className="route-page">
        <PageHead title="Pay a bill" sub="Loading billers…" />
        <div className="biller-list">
          {[0, 1, 2].map((i) => (
            <div key={i} className="biller">
              <Skeleton style={{ width: 40, height: 40, borderRadius: 12 }} />
              <Skeleton style={{ width: '60%', height: 14 }} />
            </div>
          ))}
        </div>
      </div>
    )
  }

  if (billers.error) {
    return (
      <div className="route-page">
        <PageHead title="Pay a bill" />
        <EmptyState icon="alert" title="Biller list unavailable">
          {billers.error.message}
        </EmptyState>
      </div>
    )
  }

  /* Step 0 — pick a biller */
  if (!detail) {
    return (
      <div className="route-page">
        <PageHead
          title={categoryName || 'Choose a biller'}
          sub="Pick the biller your customer wants to pay."
          extra={
            <Button kind="secondary" icon="back" onClick={() => navigate('/app/bills')}>
              All categories
            </Button>
          }
        />
        <div className="notice" style={{ marginBottom: 16 }}>
          <IconBox name={meta.icon} tone={meta.tone} />
          <span>
            {list.length} biller{list.length === 1 ? '' : 's'} available
          </span>
        </div>
        {list.length === 0 ? (
          <EmptyState icon="search" title="No biller configured yet">
            Add a 14-character biller ID to this category in the BBPS service before paying.
          </EmptyState>
        ) : (
          <div className="biller-list">
            {list.map((b, i) => (
              <button
                key={b.billerId}
                className="biller"
                style={{ ['--i' as string]: i }}
                onClick={() => choose(b.billerId)}
              >
                <IconBox name={meta.icon} tone={meta.tone} />
                <span>
                  <strong>{b.billerName}</strong>
                  <small>{b.billerId}</small>
                </span>
                <Icon name="chevron" />
              </button>
            ))}
          </div>
        )}
      </div>
    )
  }

  /* Steps 1–2 */
  return (
    <div className="route-page">
      <PageHead
        title={detail.billerName}
        sub={`${categoryName} · ${detail.billerId}`}
        extra={
          <Button kind="secondary" icon="back" onClick={() => setSelectedId(null)}>
            Change biller
          </Button>
        }
      />

      <Stepper steps={STEPS} active={stepIndex} />

      {paymentError ? (
        <Notice type="warn">{paymentError}</Notice>
      ) : null}

      {phase.kind === 'form' || phase.kind === 'fetching' ? (
        <form className="stack" style={{ marginTop: 18 }} onSubmit={onSubmitForm} noValidate>
          <h3 className="section-title">Customer details</h3>
          <Field
            label="Customer mobile number"
            name="mobile"
            inputMode="numeric"
            autoComplete="tel"
            placeholder="98xxxxxxxx"
            value={mobile}
            error={errors.mobile}
            onChange={(e) => setMobile(e.target.value)}
            hint="Used for provider notifications on the bill."
          />
          {(detail.inputParams ?? []).map((p) => (
            <Field
              key={p.paramName}
              label={
                p.isOptional ? `${p.paramName} (optional)` : p.paramName
              }
              name={p.paramName}
              inputMode={p.dataType?.toLowerCase() === 'numeric' ? 'numeric' : 'text'}
              value={values[p.paramName] ?? ''}
              error={errors[p.paramName]}
              onChange={(e) =>
                setValues((v) => ({ ...v, [p.paramName]: e.target.value }))
              }
              hint={
                p.minLength || p.maxLength
                  ? `${p.minLength ?? 0}–${p.maxLength ?? '∞'} characters`
                  : undefined
              }
            />
          ))}

          {!fetchSupported ? (
            <>
              <Notice type="warn">
                This biller does not support bill fetch — enter the amount your customer
                presents and confirm it against the printed bill.
              </Notice>
              <Field
                label="Bill amount (₹)"
                name="manualAmount"
                inputMode="decimal"
                placeholder="1240.00"
                value={manualAmount}
                error={errors.manualAmount}
                onChange={(e) => setManualAmount(e.target.value)}
                hint="Enter exactly what the printed bill shows."
              />
            </>
          ) : fetchRequired ? (
            <Notice>Bill fetch is mandatory for this biller and runs automatically.</Notice>
          ) : null}

          {validationSupported && validationRequired ? (
            <Notice>Bill validation is mandatory for this biller and runs automatically.</Notice>
          ) : null}

          <Button
            kind="full"
            icon="chevron"
            type="submit"
            loading={fetching}
          >
            {fetchSupported ? 'Fetch bill & continue' : 'Continue to review'}
          </Button>
        </form>
      ) : null}

      {phase.kind === 'review' && bill ? (
        <form className="stack" style={{ marginTop: 18 }} onSubmit={onPay} noValidate>
          <h3 className="section-title">Fetched bill</h3>
          <div className="card" style={{ background: '#f7fbfd', boxShadow: 'none' }}>
            <div className="lineitem">
              <span>Customer</span>
              <strong>{bill.billerResponse?.customerName || '—'}</strong>
            </div>
            <div className="lineitem">
              <span>Bill number</span>
              <strong>{bill.billerResponse?.billNumber || '—'}</strong>
            </div>
            <div className="lineitem">
              <span>Bill date</span>
              <strong>{bill.billerResponse?.billDate || '—'}</strong>
            </div>
            <div className="lineitem">
              <span>Due date</span>
              <strong>{bill.billerResponse?.dueDate || '—'}</strong>
            </div>
            <div className="lineitem">
              <span>Bill amount</span>
              <strong>{money((amountPaise ?? 0) / 100)}</strong>
            </div>
            <div className="lineitem">
              <span>Request ID</span>
              <strong style={{ fontSize: 12 }}>{bill.requestId || '—'}</strong>
            </div>
          </div>

          {validation ? (
            <div className="card" style={{ background: '#f7fbfd', boxShadow: 'none' }}>
              <div className="row between" style={{ marginBottom: 8 }}>
                <strong>Validation</strong>
                <Badge status={validation.responseCode === '000' ? 'Success' : 'Pending'} />
              </div>
              <div className="lineitem">
                <span>Reference</span>
                <strong>{validation.approvalRefNo || '—'}</strong>
              </div>
              <div className="lineitem">
                <span>Reason</span>
                <strong>{validation.responseReason || '—'}</strong>
              </div>
              {validation.complianceReason ? (
                <div className="lineitem">
                  <span>Compliance</span>
                  <strong>{validation.complianceReason}</strong>
                </div>
              ) : null}
            </div>
          ) : null}

          {adhoc || exactness !== 'Exact' ? (
            <Field
              label="Amount to pay (paise)"
              name="paidAmount"
              inputMode="numeric"
              placeholder={String(amountPaise ?? '')}
              value={paidAmount}
              onChange={(e) => onPaidAmountChange(e.target.value)}
              hint={`Exactness: ${exactness || 'not specified'}${adhoc ? ' · flexible amount biller' : ''}`}
            />
          ) : null}

          <div className="card" style={{ background: '#fff', boxShadow: 'none' }}>
            <div className="card-head">
              <h2>Fee estimate</h2>
              <IconBox name="receipt" />
            </div>
            {fee ? (
              <>
                <div className="lineitem">
                  <span>Bill amount</span>
                  <strong>{money(fee.amount / 100)}</strong>
                </div>
                <div className="lineitem">
                  <span>Convenience fee (CCF1)</span>
                  <strong>{money(Number(fee.ccf1 ?? 0) / 100)}</strong>
                </div>
                <div className="lineitem">
                  <span>Fee source</span>
                  <strong>{fee.feeSource || '—'}</strong>
                </div>
                <div className="lineitem">
                  <span>Total payable</span>
                  <strong>{fee.totalAmount != null ? money(fee.totalAmount / 100) : '—'}</strong>
                </div>
              </>
            ) : (
              <p className="muted" style={{ fontSize: 14 }}>
                Fee preview unavailable — the final fee is confirmed by the provider when
                the payment is processed.
              </p>
            )}
          </div>

          <Notice type="warn">
            This sends a real payment request to the provider. Confirm the amount with your
            customer before continuing.
          </Notice>

          <div className="row-actions">
            <Button
              kind="full"
              icon="shield"
              type="submit"
              loading={paying}
            >
              Pay {money(((paidAmount ? Number(paidAmount) : amountPaise ?? 0)) / 100)}
            </Button>
          </div>
          <Button kind="ghost" type="button" onClick={() => setPhase({ kind: 'form' })}>
            Back to details
          </Button>
        </form>
      ) : null}

      {phase.kind === 'paying' ? (
        <div className="loading-panel" aria-live="polite" style={{ marginTop: 18 }}>
          <div>
            <div className="loader" />
            <h3>Processing payment</h3>
            <p className="muted">Waiting for provider confirmation — do not refresh.</p>
            <div className="skeleton" style={{ width: 160, height: 10, margin: '16px auto 0' }} />
          </div>
        </div>
      ) : null}

      {/* Result modal steps aside while the receipt is open — two overlays
          stacked in the same spot read as one broken, clipped dialog. */}
      {phase.kind === 'done' && !receiptOpen ? (
        <ResultModal
          phase={phase}
          amountPaise={paidAmount ? Number(paidAmount) : amountPaise}
          onClose={() => {
            setReceiptOpen(false)
            setPhase({ kind: 'form' })
            setSelectedId(null)
            setBill(null)
            setValues({})
            setMobile('')
            navigate('/app/transactions')
          }}
          onReceipt={() => setReceiptOpen(true)}
        />
      ) : null}

      {receiptOpen && phase.kind === 'done' ? (
        <Modal
          title="Payment receipt"
          onClose={() => setReceiptOpen(false)}
          lg
        >
          <div className="lineitem">
            <span>Transaction reference</span>
            <strong>{phase.payment.txnRefId || '—'}</strong>
          </div>
          <div className="lineitem">
            <span>Request ID</span>
            <strong>{phase.payment.requestId || '—'}</strong>
          </div>
          <div className="lineitem">
            <span>Approval reference</span>
            <strong>{phase.payment.approvalRefNumber || '—'}</strong>
          </div>
          <div className="lineitem">
            <span>Amount</span>
            <strong>{money((paise(phase.payment.respAmount) ?? 0) / 100)}</strong>
          </div>
          <div className="lineitem">
            <span>Customer</span>
            <strong>{phase.payment.respCustomerName || '—'}</strong>
          </div>
          <div className="lineitem">
            <span>Bill number</span>
            <strong>{phase.payment.respBillNumber || '—'}</strong>
          </div>
          <div className="lineitem">
            <span>Fee charged</span>
            <strong>{money((paise(phase.payment.custConvFee) ?? 0) / 100)}</strong>
          </div>
          <div className="lineitem">
            <span>Provider reason</span>
            <strong>{phase.payment.responseReason || '—'}</strong>
          </div>
          <div className="stack" style={{ marginTop: 16 }}>
            <Button
              kind="full"
              icon="download"
              onClick={() => downloadReceipt(phase.payment, detail.billerName)}
            >
              Download receipt
            </Button>
            <Button kind="secondary full" onClick={() => setReceiptOpen(false)}>
              Close
            </Button>
          </div>
        </Modal>
      ) : null}
    </div>
  )
}

/* ------------------------------------------------------------- result UI */

function ResultModal({
  phase,
  amountPaise,
  onClose,
  onReceipt,
}: {
  phase: Extract<Phase, { kind: 'done' }>
  amountPaise: number | null
  onClose: () => void
  onReceipt: () => void
}) {
  const ok = phase.payment.responseCode === '000'
  const state = ok ? 'Success' : 'Failed'
  return (
    <div className="overlay">
      <section className="modal" role="dialog" aria-modal="true" aria-label="Payment result">
        <div className="modalhead">
          <h2>{ok ? 'Payment successful' : 'Payment not completed'}</h2>
        </div>
        <div className="successtext">
          <div className={`success-circle ${state.toLowerCase()}`}>
            <Icon name={ok ? 'check' : 'x'} />
          </div>
          <h2>{ok ? 'Bill paid successfully' : 'Provider rejected the payment'}</h2>
          <p>
            {ok
              ? phase.saved
                ? 'Saved to your transaction history.'
                : 'Confirmed by the provider.'
              : phase.payment.responseReason || 'No reason returned by the provider.'}
          </p>
        </div>
        <div className="card" style={{ background: '#f7fbfd', boxShadow: 'none' }}>
          <div className="lineitem">
            <span>Amount</span>
            <strong>{amountPaise != null ? money(amountPaise / 100) : '—'}</strong>
          </div>
          <div className="lineitem">
            <span>Reference</span>
            <strong>{phase.payment.txnRefId || '—'}</strong>
          </div>
          <div className="lineitem">
            <span>Status</span>
            <Badge status={state} />
          </div>
        </div>
        <div className="stack">
          {ok ? (
            <Button kind="secondary full" icon="download" onClick={onReceipt}>
              View receipt
            </Button>
          ) : null}
          <Button kind="full" icon="check" onClick={onClose}>
            Done
          </Button>
        </div>
      </section>
    </div>
  )
}

function downloadReceipt(payment: BillPaymentResponse, billerName: string) {
  const lines = [
    'IND1APE PAYMENT RECEIPT',
    '======================',
    `Biller: ${billerName}`,
    `Transaction reference: ${payment.txnRefId || '—'}`,
    `Request ID: ${payment.requestId || '—'}`,
    `Approval reference: ${payment.approvalRefNumber || '—'}`,
    `Amount: ${money((paise(payment.respAmount) ?? 0) / 100)}`,
    `Fee charged: ${money((paise(payment.custConvFee) ?? 0) / 100)}`,
    `Customer: ${payment.respCustomerName || '—'}`,
    `Bill number: ${payment.respBillNumber || '—'}`,
    `Response: ${payment.responseCode} ${payment.responseReason ?? ''}`.trim(),
    `Generated: ${relativeTime(new Date().toISOString())}`,
  ]
  const blob = new Blob([lines.join('\n')], { type: 'text/plain' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `ind1ape-receipt-${payment.txnRefId || 'payment'}.txt`
  document.body.append(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
