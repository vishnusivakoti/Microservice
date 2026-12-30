import { useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import {
  Badge,
  Button,
  EmptyState,
  Icon,
  IconBox,
  Modal,
  Notice,
  PageHead,
  Skeleton,
} from '../../design/components'
import { money } from '../../lib/money'
import { parseBackendDate, relativeTime } from '../../lib/dates'
import { useDebounced } from '../../lib/motion'
import { useFetch } from '../../lib/useFetch'
import {
  fetchPaymentRecords,
  fetchTransactionHistory,
} from '../../api/transactions'
import { transactionStatus } from '../../api/payments'
import { ApiError } from '../../api/client'
import type { PaymentRecord, Transaction, TxnInfo } from '../../api/types'

type Source = 'payments' | 'history'
type StatusFilter = 'All' | 'Success' | 'Pending' | 'Failed'

interface Row {
  key: string
  name: string
  reference: string
  amount: number | null
  status: string | null
  mode: string | null
  time: Date | null
  requestId: string | null
  raw: PaymentRecord | Transaction
}

function fromPayment(r: PaymentRecord): Row {
  const amount = r.respAmount && /^\d+$/.test(r.respAmount) ? Number(r.respAmount) / 100 : null
  const ok = r.responseCode === '000'
  return {
    key: `p${r.id}`,
    name: r.billerName || 'Bill payment',
    reference: r.txnRefId || r.requestId || '—',
    amount,
    status: ok ? 'Success' : r.responseCode ? 'Failed' : null,
    mode: r.paymentMode,
    time: parseBackendDate(r.createdAt),
    requestId: r.requestId,
    raw: r,
  }
}

function fromTransaction(t: Transaction): Row {
  const amount = t.amount && /^\d+(\.\d+)?$/.test(t.amount) ? Number(t.amount) : null
  return {
    key: `t${t.id}`,
    name: t.billerName || 'Transaction',
    reference: t.transactionRefId || t.requestId || '—',
    amount,
    status: t.status,
    mode: t.paymentMode,
    time: parseBackendDate(t.transactionDate),
    requestId: t.requestId,
    raw: t,
  }
}

export default function TransactionsPage() {
  const navigate = useNavigate()
  const [source, setSource] = useState<Source>('payments')
  const [query, setQuery] = useState('')
  const [status, setStatus] = useState<StatusFilter>('All')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [detail, setDetail] = useState<Row | null>(null)
  const [statusOpen, setStatusOpen] = useState(false)
  const [trackValue, setTrackValue] = useState('')
  const [tracked, setTracked] = useState<TxnInfo[] | null>(null)
  const [trackError, setTrackError] = useState<string | null>(null)
  const [tracking, setTracking] = useState(false)

  const debounced = useDebounced(query, 300)
  const payments = useFetch(fetchPaymentRecords, [source])
  const history = useFetch(fetchTransactionHistory, [source])

  const rows: Row[] = useMemo(() => {
    const list = source === 'payments' ? (payments.data ?? []) : (history.data ?? [])
    return source === 'payments'
      ? list.map((r) => fromPayment(r as PaymentRecord))
      : list.map((t) => fromTransaction(t as Transaction))
  }, [source, payments.data, history.data])

  const filtered = useMemo(() => {
    const q = debounced.trim().toLowerCase()
    return rows.filter((r) => {
      if (status !== 'All' && r.status !== status) return false
      if (from) {
        const key = r.time ? r.time.toISOString().slice(0, 10) : ''
        if (!key || key < from) return false
      }
      if (to) {
        const key = r.time ? r.time.toISOString().slice(0, 10) : ''
        if (!key || key > to) return false
      }
      if (!q) return true
      return `${r.name} ${r.reference} ${r.requestId ?? ''} ${r.mode ?? ''}`
        .toLowerCase()
        .includes(q)
    })
  }, [rows, status, from, to, debounced])

  const loading = source === 'payments' ? payments.loading : history.loading
  const error = source === 'payments' ? payments.error : history.error

  async function onTrack(e: React.FormEvent) {
    e.preventDefault()
    const value = trackValue.trim()
    if (!value) return
    setTracking(true)
    setTrackError(null)
    setTracked(null)
    try {
      const res = await transactionStatus({ trackType: 'TRANS_REF_ID', trackValue: value })
      setTracked(res.txnList ?? [])
      if (!res.txnList?.length) setTrackError('No transaction found for that reference.')
    } catch (err) {
      setTrackError(err instanceof ApiError ? err.message : 'Lookup failed.')
    } finally {
      setTracking(false)
    }
  }

  function exportCsv() {
    const header = ['Service', 'Reference', 'Amount', 'Status', 'Mode', 'Time']
    const lines = filtered.map((r) =>
      [
        r.name,
        r.reference,
        r.amount != null ? r.amount.toFixed(2) : '',
        r.status ?? '',
        r.mode ?? '',
        r.time ? r.time.toISOString() : '',
      ]
        .map((v) => `"${String(v).replace(/"/g, '""')}"`)
        .join(','),
    )
    const blob = new Blob([[header.join(','), ...lines].join('\n')], {
      type: 'text/csv',
    })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = 'ind1ape-transactions.csv'
    document.body.append(a)
    a.click()
    a.remove()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  }

  return (
    <div className="route-page">
      <PageHead
        title="Transaction history"
        sub="Search and reconcile customer payments."
        extra={
          <Button kind="secondary" icon="download" onClick={exportCsv}>
            Export CSV
          </Button>
        }
      />

      <div className="card">
        <div className="filters">
          <div className="field grow">
            <label htmlFor="tx-search">Search service or reference ID</label>
            <div className="searchfield">
              <Icon name="search" />
              <input
                id="tx-search"
                placeholder="Transaction ID, request ID, biller"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
              />
            </div>
          </div>
          <div className="field">
            <label htmlFor="tx-from">From date</label>
            <input
              id="tx-from"
              type="date"
              value={from}
              onChange={(e) => setFrom(e.target.value)}
            />
          </div>
          <div className="field">
            <label htmlFor="tx-to">To date</label>
            <input id="tx-to" type="date" value={to} onChange={(e) => setTo(e.target.value)} />
          </div>
        </div>

        <div className="pills" style={{ marginTop: 15 }}>
          {(['All', 'Success', 'Pending', 'Failed'] as StatusFilter[]).map((s) => (
            <button
              key={s}
              className={`pill ${status === s ? 'active' : ''}`.trim()}
              onClick={() => setStatus(s)}
            >
              {s}
            </button>
          ))}
        </div>

        <div className="pills" style={{ marginTop: 10 }}>
          <button
            className={`pill ${source === 'payments' ? 'active' : ''}`.trim()}
            onClick={() => setSource('payments')}
          >
            Provider payments
          </button>
          <button
            className={`pill ${source === 'history' ? 'active' : ''}`.trim()}
            onClick={() => setSource('history')}
          >
            Own records
          </button>
          <button
            className={`pill ${statusOpen ? 'active' : ''}`.trim()}
            onClick={() => setStatusOpen(true)}
          >
            Provider status lookup
          </button>
        </div>
      </div>

      <section className="section">
        <div className="section-head">
          <h2>{source === 'payments' ? 'All payments' : 'All records'}</h2>
          <span className="sm">{filtered.length} results</span>
        </div>

        <div className="card unpadded">
          {loading ? (
            <div style={{ padding: 18 }}>
              {[0, 1, 2, 3].map((i) => (
                <div key={i} className="row" style={{ gap: 12, marginBottom: 16 }}>
                  <Skeleton style={{ width: 40, height: 40, borderRadius: 12 }} />
                  <Skeleton style={{ width: '40%', height: 14 }} />
                  <Skeleton style={{ width: 80, height: 14, marginLeft: 'auto' }} />
                </div>
              ))}
            </div>
          ) : error ? (
            <EmptyState icon="alert" title="History unavailable">
              {error.message} — {error.status === 401 ? 'sign in again' : 'try again later'}.
            </EmptyState>
          ) : filtered.length === 0 ? (
            <EmptyState icon="search" title="No transactions found">
              Try a different search or filter.
            </EmptyState>
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Service</th>
                    <th className="hide-mobile">Reference</th>
                    <th>Amount</th>
                    <th>Status</th>
                    <th className="hide-mobile">Mode</th>
                    <th />
                  </tr>
                </thead>
                <tbody>
                  {filtered.map((r) => (
                    <tr
                      key={r.key}
                      tabIndex={0}
                      role="button"
                      aria-label={`View ${r.name}`}
                      onClick={() => setDetail(r)}
                      onKeyDown={(e) => {
                        if (e.key === 'Enter' || e.key === ' ') {
                          e.preventDefault()
                          setDetail(r)
                        }
                      }}
                    >
                      <td>
                        <div className="row">
                          <IconBox name="receipt" />
                          <div>
                            <strong>{r.name}</strong>
                            <small>{relativeTime(r.time)}</small>
                          </div>
                        </div>
                      </td>
                      <td className="hide-mobile">{r.reference}</td>
                      <td className="amount">{money(r.amount)}</td>
                      <td>
                        <Badge status={r.status} />
                      </td>
                      <td className="hide-mobile">{r.mode || '—'}</td>
                      <td>
                        <Icon name="chevron" />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </section>

      {detail ? (
        <Modal title="Transaction details" onClose={() => setDetail(null)} lg>
          <div className="row between">
            <div className="row">
              <IconBox name="receipt" />
              <div>
                <strong>{detail.name}</strong>
                <div className="sm">{relativeTime(detail.time)}</div>
              </div>
            </div>
            <Badge status={detail.status} />
          </div>
          <div style={{ margin: '17px 0', borderTop: '1px solid var(--line)' }}>
            <div className="lineitem">
              <span>Amount</span>
              <strong>{money(detail.amount)}</strong>
            </div>
            <div className="lineitem">
              <span>Reference</span>
              <strong style={{ fontSize: 13 }}>{detail.reference}</strong>
            </div>
            <div className="lineitem">
              <span>Request ID</span>
              <strong style={{ fontSize: 13 }}>{detail.requestId || '—'}</strong>
            </div>
            <div className="lineitem">
              <span>Mode</span>
              <strong>{detail.mode || '—'}</strong>
            </div>
            <div className="lineitem">
              <span>Time</span>
              <strong>{detail.time ? relativeTime(detail.time) : '—'}</strong>
            </div>
          </div>
          {detail.status === 'Pending' ? (
            <Notice type="warn">
              Confirm provider status before retrying. This interface never auto-retries a
              payment.
            </Notice>
          ) : null}
          <div className="stack" style={{ marginTop: 15 }}>
            <Button
              kind="secondary full"
              icon="search"
              onClick={() => {
                setTrackValue(detail.reference)
                setStatusOpen(true)
                setDetail(null)
              }}
            >
              Check provider status
            </Button>
            <Button
              kind="full"
              icon="headset"
              onClick={() => navigate('/app/support')}
            >
              Register a complaint
            </Button>
          </div>
        </Modal>
      ) : null}

      {statusOpen ? (
        <Modal title="Provider status lookup" onClose={() => setStatusOpen(false)}>
          <form className="stack" onSubmit={onTrack}>
            <div className="field">
              <label htmlFor="track-ref">Transaction reference</label>
              <div className="searchfield">
                <Icon name="search" />
                <input
                  id="track-ref"
                  placeholder="TRANS_REF_ID from the receipt"
                  value={trackValue}
                  onChange={(e) => setTrackValue(e.target.value)}
                />
              </div>
            </div>
            <Button kind="full" icon="chevron" type="submit" loading={tracking}>
              Look up status
            </Button>
          </form>

          {trackError ? (
            <div style={{ marginTop: 14 }}>
              <Notice type="warn">{trackError}</Notice>
            </div>
          ) : null}

          {tracked && tracked.length > 0 ? (
            <div style={{ marginTop: 16 }}>
              <div className="card" style={{ background: '#f7fbfd', boxShadow: 'none' }}>
                {tracked.map((t, i) => (
                  <div key={`${t.txnReferenceId}-${i}`}>
                    <div className="lineitem">
                      <span>Biller</span>
                      <strong>{t.billerId || '—'}</strong>
                    </div>
                    <div className="lineitem">
                      <span>Amount</span>
                      <strong>{money(t.amount ? Number(t.amount) / 100 : null)}</strong>
                    </div>
                    <div className="lineitem">
                      <span>Status</span>
                      <strong>{t.txnStatus || '—'}</strong>
                    </div>
                    <div className="lineitem">
                      <span>Reference</span>
                      <strong style={{ fontSize: 13 }}>{t.txnReferenceId || '—'}</strong>
                    </div>
                    <div className="lineitem">
                      <span>Date</span>
                      <strong>{t.txnDate || '—'}</strong>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          ) : null}
        </Modal>
      ) : null}
    </div>
  )
}
