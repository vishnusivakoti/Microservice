import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import {
  Badge,
  Button,
  EmptyState,
  Icon,
  IconBox,
  LineItem,
  Modal,
  PageHead,
  Notice,
} from '../../design/components'
import { MASKED_BALANCE, money } from '../../lib/money'
import { relativeTime } from '../../lib/dates'
import { useFetch } from '../../lib/useFetch'
import { fetchTransactionHistory } from '../../api/transactions'
import { useAuth } from '../../auth/context'
import type { Transaction } from '../../api/types'
import { parseBackendDate } from '../../lib/dates'

/**
 * Retailer wallet. The BBPS service exposes no wallet/balance endpoint yet
 * (deposit-enquiry reads the BillAvenue agent ledger, not a user wallet), so
 * the balance is honestly unavailable rather than invented.
 */
export default function WalletPage() {
  const navigate = useNavigate()
  const { name } = useAuth()
  const [hidden, setHidden] = useState(true)
  const [topupOpen, setTopupOpen] = useState(false)
  const history = useFetch(fetchTransactionHistory, [])

  const walletRows: Transaction[] = (history.data ?? []).filter(
    (t) => (t.paymentChannel ?? '').toLowerCase().includes('wallet'),
  )

  const initials = (name ?? 'R').trim().charAt(0).toUpperCase() || 'R'

  return (
    <div className="route-page">
      <PageHead
        title="Retailer wallet"
        sub="Manage BBPS prefunding and review wallet movements."
        extra={<span className="badge neutral">Balance unavailable</span>}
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
            <div className="wallet-value">
              {hidden ? MASKED_BALANCE : <span>—</span>}
            </div>
            <small>Retailer wallet · no balance endpoint yet</small>
          </div>
          <div className="wallet-actions">
            <Button
              kind="cyan"
              icon="plus"
              onClick={() => setTopupOpen(true)}
              aria-disabled="true"
            >
              Add money
            </Button>
            <Button kind="ghost" icon="receipt" onClick={() => navigate('/app/transactions')}>
              Wallet statement
            </Button>
          </div>
        </div>

        <div className="card">
          <div className="card-head">
            <h2>How your wallet works</h2>
            <IconBox name="wallet" />
          </div>
          <div className="timeline">
            <div className="timeitem">
              <span className="circle">
                <Icon name="plus" />
              </span>
              <div>
                <strong>Top up retailer wallet</strong>
                <small>Fund your Bill Avenue wallet.</small>
              </div>
            </div>
            <div className="timeitem">
              <span className="circle">
                <Icon name="cash" />
              </span>
              <div>
                <strong>Collect from customer</strong>
                <small>Cash or separate UPI collection.</small>
              </div>
            </div>
            <div className="timeitem">
              <span className="circle">
                <Icon name="receipt" />
              </span>
              <div>
                <strong>Pay bill from wallet</strong>
                <small>Provider returns transaction status.</small>
              </div>
            </div>
          </div>
        </div>
      </div>

      <section className="section">
        <div className="section-head">
          <h2>Wallet activity</h2>
          <button className="link" onClick={() => navigate('/app/transactions')}>
            All transactions
          </button>
        </div>
        <div className="card unpadded">
          {history.loading ? (
            <div className="blank">
              <div className="loader" />
              <p className="muted">Loading wallet activity…</p>
            </div>
          ) : history.error ? (
            <EmptyState icon="alert" title="Activity unavailable">
              {history.error.message}
            </EmptyState>
          ) : walletRows.length === 0 ? (
            <EmptyState icon="wallet" title="No wallet movements yet">
              Wallet top-ups appear here once the wallet service is connected.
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
                  {walletRows.map((t) => (
                    <tr key={t.id}>
                      <td>
                        <div className="row">
                          <IconBox name="wallet" />
                          <div>
                            <strong>{t.billerName || 'Wallet movement'}</strong>
                            <small>{relativeTime(t.transactionDate)}</small>
                          </div>
                        </div>
                      </td>
                      <td className="hide-mobile">{t.transactionRefId || '—'}</td>
                      <td className="amount">{money(t.amount)}</td>
                      <td>
                        <Badge status={t.status} />
                      </td>
                      <td className="hide-mobile">{t.paymentMode || '—'}</td>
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

      <section className="section">
        <div className="card">
          <div className="card-head">
            <h2>Account funding</h2>
            <IconBox name="bank" />
          </div>
          <Notice type="warn">
            Wallet funding is not connected to a payment provider in this deployment. The
            amount you can spend comes from your prefunded BillAvenue agent deposit.
          </Notice>
          <div style={{ marginTop: 16 }}>
            <LineItem label="Retailer">
              <span className="row" style={{ gap: 8 }}>
                <span className="avatar" style={{ width: 26, height: 26, fontSize: 12 }}>
                  {initials}
                </span>
                {name ?? 'Retailer'}
              </span>
            </LineItem>
            <LineItem label="Available balance">
              <span className="muted">Not exposed by the backend yet</span>
            </LineItem>
          </div>
          <div className="row-actions" style={{ marginTop: 16 }}>
            <Button
              kind="secondary"
              icon="bank"
              onClick={() => setTopupOpen(true)}
            >
              Request top-up
            </Button>
            <Button kind="ghost" icon="headset" onClick={() => navigate('/app/support')}>
              Contact support
            </Button>
          </div>
        </div>
      </section>

      {topupOpen ? (
        <Modal title="Add money" onClose={() => setTopupOpen(false)}>
          <Notice type="warn">
            Wallet top-up is not implemented in this deployment. No payment will be
            initiated from this screen.
          </Notice>
          <div className="stack" style={{ marginTop: 16 }}>
            <div className="lineitem">
              <span>Service status</span>
              <strong>Unavailable</strong>
            </div>
            <div className="lineitem">
              <span>Reason</span>
              <strong>No wallet endpoint in the BBPS service</strong>
            </div>
            <div className="lineitem">
              <span>Balance shown</span>
              <strong>—</strong>
            </div>
            <Button kind="full" onClick={() => setTopupOpen(false)}>
              Close
            </Button>
          </div>
        </Modal>
      ) : null}
    </div>
  )
}

/** Kept for parity with the receipt/table helpers. */
export function walletRowTime(value: Transaction['transactionDate']): string {
  const d = parseBackendDate(value)
  return d ? relativeTime(d) : '—'
}
