import { useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import {
  Badge,
  Button,
  Connect,
  Icon,
  IconBox,
  PageHead,
  Skeleton,
} from '../../design/components'
import { categoryMeta } from '../../lib/categories'
import { useFetch } from '../../lib/useFetch'
import { useMotionPlay } from '../../lib/motion'
import { greeting, dateChip, relativeTime, last7Days, dayKey } from '../../lib/dates'
import { MASKED_BALANCE, money } from '../../lib/money'
import { fetchBillersFull, fetchCategories } from '../../api/billers'
import { fetchPaymentRecords, fetchTransactionHistory } from '../../api/transactions'
import { useAuth } from '../../auth/context'
import type { PaymentRecord, Transaction } from '../../api/types'

/* ---------------------------------------------------------- metric cards */

function MetricBar({ pct, tone }: { pct: number; tone: string }) {
  return (
    <span className="metric-track" aria-hidden="true">
      <span className={`metric-fill ${tone}`} style={{ ['--fill' as string]: `${pct}%` }} />
    </span>
  )
}

function Stat({
  label,
  value,
  icon,
  tone,
  detail,
  pct,
}: {
  label: string
  value: number
  icon: 'chart' | 'checkcircle' | 'clock' | 'x'
  tone: 'blue' | 'green' | 'orange' | 'red'
  detail: React.ReactNode
  pct: number
}) {
  return (
    <article className={`stat metric-card metric-${tone}`}>
      <div className="metric-top">
        <span className="metric-label">{label}</span>
        <IconBox name={icon} tone={tone === 'blue' ? '' : tone} />
      </div>
      <div className="metric-bottom">
        <div className="metric-value">
          <span className="metric-number" data-metric={value} aria-label={String(value)}>
            {value}
          </span>
        </div>
        <div className="metric-detail">{detail}</div>
      </div>
      <MetricBar pct={pct} tone={tone} />
    </article>
  )
}

/* --------------------------------------------------------- activity chart */

interface DayPoint {
  label: string
  bbps: number
  aeps: number
}

function ActivityCard({ data }: { data: DayPoint[] }) {
  const weekly = data.reduce((sum, d) => sum + d.bbps + d.aeps, 0)
  const axisMax = Math.max(
    40,
    Math.ceil(Math.max(...data.flatMap((d) => [d.bbps, d.aeps]), 1) / 10) * 10,
  )
  const ticks = [axisMax, axisMax * 0.75, axisMax * 0.5, axisMax * 0.25, 0]

  return (
    <article className="card analytics-card activity-card" aria-label="Payment activity">
      <div className="analytics-title">
        <div>
          <h2>Payment activity</h2>
          <p className="sm">Transactions over the last 7 days</p>
        </div>
        <div className="analytics-period">
          <Icon name="calendar" /> 7 days
        </div>
      </div>
      <div className="activity-summary">
        <div className="activity-total">
          <span className="metric-number" data-metric={weekly} aria-label={String(weekly)}>
            {weekly}
          </span>
        </div>
        <span className="sm">Total transactions</span>
      </div>
      <div className="activity-chart">
        <div className="axis-labels">
          {ticks.map((t) => (
            <span key={t}>{Math.round(t)}</span>
          ))}
        </div>
        <div className="plot">
          <div className="plot-grid" aria-hidden="true">
            {ticks.map((t) => (
              <span key={t} />
            ))}
          </div>
          <div className="plot-bars">
            {data.map((d, i) => (
              <div
                key={d.label}
                className="plot-day"
                style={{ ['--delay' as string]: `${i * 55}ms` }}
                tabIndex={0}
                aria-label={`${d.label}: BBPS ${d.bbps}, AEPS ${d.aeps}`}
              >
                <div className="plot-tooltip" role="tooltip">
                  <strong>{d.label}</strong>
                  <span>
                    <i className="legend-dot bbps" /> BBPS <b>{d.bbps}</b>
                  </span>
                  <span>
                    <i className="legend-dot aeps" /> AEPS <b>{d.aeps}</b>
                  </span>
                </div>
                <div
                  className="plot-bar bbps"
                  style={{ ['--height' as string]: `${(d.bbps / axisMax) * 100}%` }}
                />
                <div
                  className="plot-bar aeps"
                  style={{ ['--height' as string]: `${(d.aeps / axisMax) * 100}%` }}
                />
              </div>
            ))}
          </div>
        </div>
        <div className="axis-space" />
        <div className="plot-labels">
          {data.map((d) => (
            <span key={d.label}>{d.label}</span>
          ))}
        </div>
      </div>
      <div className="activity-footer">
        <div className="activity-legend">
          <span>
            <i className="legend-dot bbps" /> BBPS
          </span>
          <span>
            <i className="legend-dot aeps" /> AEPS
          </span>
        </div>
        <span className="sm">Provider records</span>
      </div>
    </article>
  )
}

/* -------------------------------------------------------- completion card */

function CompletionCard({
  success,
  pending,
  failed,
}: {
  success: number
  pending: number
  failed: number
}) {
  const total = success + pending + failed
  const percent = total ? Math.round((success / total) * 100) : 0
  const groups: [string, number, string][] = [
    ['Successful', success, 'good'],
    ['Pending', pending, 'waiting'],
    ['Failed', failed, 'bad'],
  ]
  const circumference = 2 * Math.PI * 48
  let cumulative = 0
  const arcs = groups
    .map(([name, count, tone]) => {
      const portion = total ? (count / total) * circumference : 0
      const gap = count ? Math.min(3, portion * 0.16) : 0
      const dash = Math.max(0, portion - gap)
      const offset = -cumulative
      cumulative += portion
      if (!count) return null
      return (
        <circle
          key={name}
          className={`completion-arc ${tone}`}
          cx="60"
          cy="60"
          r="48"
          style={{
            ['--dash' as string]: `${dash} ${circumference - dash}`,
            ['--circ' as string]: String(circumference),
          }}
          strokeDasharray={`${dash} ${circumference - dash}`}
          strokeDashoffset={offset}
          transform="rotate(-90 60 60)"
        />
      )
    })
    .filter(Boolean)

  return (
    <article className="card analytics-card completion-card">
      <div className="analytics-title">
        <div>
          <h2>Completion rate</h2>
          <p className="sm">Transaction status breakdown</p>
        </div>
        <IconBox name="checkcircle" tone="green" />
      </div>
      <div className="completion-main">
        <div
          className="completion-donut"
          role="img"
          aria-label={`${percent}% success rate, ${success} successful, ${pending} pending, ${failed} failed`}
        >
          <svg className="completion-svg" viewBox="0 0 120 120" aria-hidden="true">
            <circle className="completion-track" cx="60" cy="60" r="48" />
            {arcs}
          </svg>
          <div className="completion-center">
            <strong>
              <span className="metric-number" data-metric={percent} data-suffix="%">
                {percent}%
              </span>
            </strong>
            <span>Success rate</span>
          </div>
        </div>
        <div className="completion-legend">
          {groups.map(([name, count, tone]) => (
            <div key={name} className="completion-item">
              <span className="completion-name">
                <i className={`completion-dot ${tone}`} />
                {name}
              </span>
              <strong>{count}</strong>
              <span className="completion-percent">
                {total ? Math.round((count / total) * 100) : 0}%
              </span>
            </div>
          ))}
        </div>
      </div>
      <div className="completion-summary">
        <span>
          <Icon name="checkcircle" /> <strong>{success}</strong> of {total} transactions
          completed
        </span>
      </div>
    </article>
  )
}

/* ------------------------------------------------------------------ page */

export default function DashboardPage() {
  const navigate = useNavigate()
  const { name } = useAuth()
  const [hidden, setHidden] = useState(true)

  const categories = useFetch(fetchCategories, [])
  const payments = useFetch(fetchPaymentRecords, [])
  const history = useFetch(fetchTransactionHistory, [])
  const billers = useFetch(fetchBillersFull, [])

  const motionRef = useMotionPlay<HTMLDivElement>()

  const rows: { id: string; name: string; reference: string; amount: number | null; status: string | null; time: string }[] =
    useMemo(() => {
      const fromPayments: PaymentRecord[] = payments.data ?? []
      const fromHistory: Transaction[] = history.data ?? []
      const a = fromPayments.map((r) => ({
        id: `p${r.id}`,
        name: r.billerName || 'Bill payment',
        reference: r.txnRefId || r.requestId || '—',
        amount: r.respAmount && /^\d+$/.test(r.respAmount) ? Number(r.respAmount) / 100 : null,
        status: r.responseCode === '000' ? 'Success' : r.responseCode ? 'Failed' : null,
        time: r.createdAt ? relativeTime(Array.isArray(r.createdAt) ? localIso(r.createdAt) : r.createdAt) : '—',
      }))
      const b = fromHistory.map((t) => ({
        id: `t${t.id}`,
        name: t.billerName || 'Transaction',
        reference: t.transactionRefId || t.requestId || '—',
        amount: t.amount && /^\d+(\.\d+)?$/.test(t.amount) ? Number(t.amount) : null,
        status: t.status,
        time: t.transactionDate ? relativeTime(t.transactionDate) : '—',
      }))
      const seen = new Set<string>()
      return [...a, ...b]
        .filter((r) => {
          const key = r.reference
          if (seen.has(key)) return false
          seen.add(key)
          return true
        })
        .slice(0, 4)
    }, [payments.data, history.data])

  const counts = useMemo(() => {
    const all = [
      ...(payments.data ?? []).map((r) =>
        r.responseCode === '000' ? 'Success' : r.responseCode ? 'Failed' : 'Pending',
      ),
      ...(history.data ?? []).map((t) => t.status ?? 'Pending'),
    ]
    return {
      success: all.filter((s) => s === 'Success').length,
      pending: all.filter((s) => s !== 'Success' && s !== 'Failed').length,
      failed: all.filter((s) => s === 'Failed').length,
    }
  }, [payments.data, history.data])

  const activity: DayPoint[] = useMemo(() => {
    const days = last7Days()
    const buckets = new Map<string, { bbps: number; aeps: number }>()
    for (const d of days) buckets.set(d.key, { bbps: 0, aeps: 0 })
    const bump = (iso: unknown, aeps: boolean) => {
      const date = Array.isArray(iso) ? localIso(iso) : iso
      if (!date) return
      const key = dayKey(new Date(date as string))
      const bucket = buckets.get(key)
      if (!bucket) return
      if (aeps) bucket.aeps += 1
      else bucket.bbps += 1
    }
    for (const r of payments.data ?? []) bump(r.createdAt, false)
    for (const t of history.data ?? []) bump(t.transactionDate, true)
    return days.map((d) => ({ label: d.label, ...(buckets.get(d.key) ?? { bbps: 0, aeps: 0 }) }))
  }, [payments.data, history.data])

  const initials = (name ?? 'R').trim().charAt(0).toUpperCase() || 'R'
  const loading = categories.loading || payments.loading
  const total = counts.success + counts.pending + counts.failed
  const pct = (n: number) => (total ? Math.round((n / total) * 100) : 0)

  const quick: { label: string; icon: 'receipt' | 'fingerprint' | 'plus' | 'swap'; tone: '' | 'green' | 'orange' | 'purple'; sub: string; go: () => void }[] = [
    { label: 'Pay a bill', icon: 'receipt', tone: '', sub: 'BBPS payments', go: () => navigate('/app/bills') },
    { label: 'Withdraw cash', icon: 'fingerprint', tone: 'green', sub: 'AEPS', go: () => navigate('/app/aeps') },
    { label: 'Add money', icon: 'plus', tone: 'orange', sub: 'Top up wallet', go: () => navigate('/app/wallet') },
    { label: 'Track payment', icon: 'swap', tone: 'purple', sub: 'Transaction history', go: () => navigate('/app/transactions') },
  ]

  return (
    <div className="route-page" ref={motionRef}>
      <PageHead
        title={`${greeting()}, ${name ?? 'Retailer'}`}
        sub="Manage customer payments and assisted banking."
        extra={
          <span className="date-chip">
            <Icon name="calendar" /> {dateChip()}
          </span>
        }
      />

      <div className="grid-main">
        <div className="wallet">
          <div>
            <div className="row between">
              <span className="wallet-label">
                <Icon name="wallet" /> Available BBPS wallet
              </span>
              <button
                className="link"
                style={{ color: '#bbe9f8', padding: 3 }}
                onClick={() => setHidden((h) => !h)}
                aria-label={hidden ? 'Show balance' : 'Hide balance'}
              >
                <Icon name={hidden ? 'eyeoff' : 'eye'} />
              </button>
            </div>
            <div className="wallet-value">{hidden ? MASKED_BALANCE : '—'}</div>
            <small>Retailer wallet · balance endpoint not connected</small>
          </div>
          <div className="wallet-actions">
            <Button kind="cyan" icon="plus" onClick={() => navigate('/app/wallet')}>
              Add money
            </Button>
            <Button kind="ghost" icon="receipt" onClick={() => navigate('/app/wallet')}>
              Wallet statement
            </Button>
          </div>
        </div>

        <div className="card">
          <div className="card-head">
            <h2>Quick actions</h2>
            <span className="badge neutral">Live</span>
          </div>
          <div className="quick-grid">
            {quick.map((q) => (
              <button key={q.label} className="quick" onClick={q.go}>
                <IconBox name={q.icon} tone={q.tone} />
                <span>
                  <strong>{q.label}</strong>
                  <small>{q.sub}</small>
                </span>
              </button>
            ))}
          </div>
        </div>
      </div>

      <section className="section">
        <div className="section-head">
          <h2>Transaction overview</h2>
          <span className="sm">All time · provider + own records</span>
        </div>
        {loading ? (
          <div className="stats metric-grid">
            {[0, 1, 2, 3].map((i) => (
              <div key={i} className="stat metric-card">
                <Skeleton style={{ width: '60%', height: 12 }} />
                <Skeleton style={{ width: '40%', height: 26, marginTop: 14 }} />
              </div>
            ))}
          </div>
        ) : (
          <div className="stats metric-grid">
            <Stat
              label="Total transactions"
              value={total}
              icon="chart"
              tone="blue"
              detail="Across all services"
              pct={100}
            />
            <Stat
              label="Successful"
              value={counts.success}
              icon="checkcircle"
              tone="green"
              detail={
                <>
                  <span className="metric-share">{pct(counts.success)}%</span> of total
                </>
              }
              pct={pct(counts.success)}
            />
            <Stat
              label="Pending"
              value={counts.pending}
              icon="clock"
              tone="orange"
              detail={
                <>
                  <span className="metric-share">{pct(counts.pending)}%</span> of total
                </>
              }
              pct={pct(counts.pending)}
            />
            <Stat
              label="Failed"
              value={counts.failed}
              icon="x"
              tone="red"
              detail={
                <>
                  <span className="metric-share">{pct(counts.failed)}%</span> of total
                </>
              }
              pct={pct(counts.failed)}
            />
          </div>
        )}
      </section>

      <section className="section">
        <div className="section-head">
          <h2>Pay bills &amp; recharge</h2>
          <div className="row">
            <Connect />
            <button className="link" onClick={() => navigate('/app/bills')}>
              View all
            </button>
          </div>
        </div>
        <div className="services stagger">
          {(categories.data ?? []).slice(0, 6).map((c, i) => {
            const meta = categoryMeta(c.categoryName)
            return (
              <button
                key={c.categoryName}
                className="service"
                style={{ ['--i' as string]: i }}
                onClick={() => navigate(`/app/bills/${encodeURIComponent(c.categoryName)}`)}
              >
                <IconBox name={meta.icon} tone={meta.tone} />
                <strong>{c.categoryName}</strong>
              </button>
            )
          })}
          {categories.loading
            ? [0, 1, 2, 3, 4, 5].map((i) => (
                <div key={i} className="service">
                  <Skeleton style={{ width: 40, height: 40, borderRadius: 12 }} />
                  <Skeleton style={{ width: '70%', height: 12, marginTop: 12 }} />
                </div>
              ))
            : null}
        </div>
        {billers.data && billers.data.length === 0 ? (
          <p className="muted" style={{ marginTop: 12, fontSize: 14 }}>
            No billers are configured in the BBPS service yet — add a 14-character biller ID
            to start accepting payments.
          </p>
        ) : null}
      </section>

      <section className="section">
        <div className="section-head">
          <h2>Recent transactions</h2>
          <button className="link" onClick={() => navigate('/app/transactions')}>
            View all
          </button>
        </div>
        <div className="card unpadded">
          {payments.loading || history.loading ? (
            <div style={{ padding: 18 }}>
              {[0, 1, 2].map((i) => (
                <div key={i} className="row" style={{ gap: 12, marginBottom: 16 }}>
                  <Skeleton style={{ width: 40, height: 40, borderRadius: 12 }} />
                  <Skeleton style={{ width: '40%', height: 14 }} />
                  <Skeleton style={{ width: 80, height: 14, marginLeft: 'auto' }} />
                </div>
              ))}
            </div>
          ) : rows.length === 0 ? (
            <div className="blank">
              <IconBox name="receipt" />
              <h3>No transactions yet</h3>
              <p>Completed bill payments appear here automatically.</p>
              <div style={{ marginTop: 14 }}>
                <Button kind="secondary" icon="receipt" onClick={() => navigate('/app/bills')}>
                  Pay a bill
                </Button>
              </div>
            </div>
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Service</th>
                    <th className="hide-mobile">Reference</th>
                    <th>Amount</th>
                    <th>Status</th>
                    <th />
                  </tr>
                </thead>
                <tbody>
                  {rows.map((r) => (
                    <tr
                      key={r.id}
                      tabIndex={0}
                      role="button"
                      aria-label={`View ${r.name}`}
                      onClick={() => navigate('/app/transactions')}
                      onKeyDown={(e) => {
                        if (e.key === 'Enter') navigate('/app/transactions')
                      }}
                    >
                      <td>
                        <div className="row">
                          <IconBox name="receipt" />
                          <div>
                            <strong>{r.name}</strong>
                            <small>{r.time}</small>
                          </div>
                        </div>
                      </td>
                      <td className="hide-mobile">{r.reference}</td>
                      <td className="amount">{money(r.amount)}</td>
                      <td>
                        <Badge status={r.status} />
                      </td>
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

      <div className="analytics analytics-v2">
        <ActivityCard data={activity} />
        <CompletionCard
          success={counts.success}
          pending={counts.pending}
          failed={counts.failed}
        />
      </div>

      <div className="row" style={{ gap: 10, marginTop: 18 }}>
        <span className="avatar" style={{ width: 30, height: 30, fontSize: 13 }}>
          {initials}
        </span>
        <span className="sm">Signed in as {name ?? 'Retailer'}</span>
      </div>
    </div>
  )
}

/** Backend LocalDateTime array [y,m,d,h,min,s,nanos] → local ISO string. */
function localIso(value: number[]): string {
  if (value.length < 6) return ''
  const [y, m, d, h = 0, min = 0, s = 0, nanos = 0] = value
  const ms = Math.floor(nanos / 1_000_000)
  const date = new Date(y, m - 1, d, h, min, s, ms)
  return Number.isNaN(date.getTime()) ? '' : date.toISOString()
}
