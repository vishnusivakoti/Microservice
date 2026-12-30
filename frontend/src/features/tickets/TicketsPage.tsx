import { useEffect, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import {
  Badge,
  Button,
  Field,
  IconBox,
  Notice,
  PageHead,
} from '../../design/components'
import { trackComplaint } from '../../api/complaints'
import { ApiError } from '../../api/client'
import type { ComplaintTrackingResponse } from '../../api/types'

interface StoredTicket {
  id: string
  status: string
  at: number
}

const STORE_KEY = 'ind1ape.tickets'

function readTickets(): StoredTicket[] {
  try {
    const raw = localStorage.getItem(STORE_KEY)
    if (!raw) return []
    const parsed: unknown = JSON.parse(raw)
    return Array.isArray(parsed) ? (parsed as StoredTicket[]) : []
  } catch {
    return []
  }
}

function writeTickets(list: StoredTicket[]) {
  try {
    localStorage.setItem(STORE_KEY, JSON.stringify(list.slice(0, 20)))
  } catch {
    /* storage unavailable */
  }
}

export default function TicketsPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const incoming = (location.state as { id?: string } | null)?.id ?? ''

  const [complaintId, setComplaintId] = useState(incoming)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [result, setResult] = useState<ComplaintTrackingResponse | null>(null)
  const [tickets, setTickets] = useState<StoredTicket[]>(readTickets)

  useEffect(() => {
    if (incoming) setComplaintId(incoming)
  }, [incoming])

  async function track(e: React.FormEvent) {
    e.preventDefault()
    const id = complaintId.trim()
    if (!id) {
      setError('Enter a complaint ID.')
      return
    }
    setBusy(true)
    setError(null)
    setResult(null)
    try {
      const res = await trackComplaint({ complaintId: id })
      setResult(res)
      const status = res.complaintStatus || res.responseReason || 'Tracked'
      setTickets((prev) => {
        const next = [
          { id, status, at: Date.now() },
          ...prev.filter((t) => t.id !== id),
        ]
        writeTickets(next)
        return next
      })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Lookup failed.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="route-page">
      <PageHead
        title="Track complaint status"
        sub="Follow up on registered complaints."
        extra={
          <Button kind="secondary" icon="plus" onClick={() => navigate('/app/support')}>
            New complaint
          </Button>
        }
      />

      <div className="split">
        <div className="card">
          <div className="card-head">
            <h2>Find a complaint</h2>
            <IconBox name="ticket" />
          </div>
          <form className="stack" onSubmit={track} noValidate>
            <Field
              label="Complaint ID"
              name="complaintId"
              placeholder="Complaint ID from registration"
              value={complaintId}
              error={error ?? undefined}
              onChange={(e) => setComplaintId(e.target.value)}
            />
            <Button kind="full" icon="search" type="submit" loading={busy}>
              Track complaint
            </Button>
          </form>

          {result ? (
            <div className="card" style={{ background: '#f8fbfd', boxShadow: 'none', marginTop: 16 }}>
              <div className="row between">
                <h3>{result.complaintId || complaintId}</h3>
                <Badge status={result.complaintStatus || 'Pending'} />
              </div>
              <div style={{ marginTop: 12 }}>
                <div className="lineitem">
                  <span>Status</span>
                  <strong>{result.complaintStatus || '—'}</strong>
                </div>
                <div className="lineitem">
                  <span>Assigned to</span>
                  <strong>{result.complaintAssigned || '—'}</strong>
                </div>
                <div className="lineitem">
                  <span>Remarks</span>
                  <strong>{result.complaintRemarks || '—'}</strong>
                </div>
                <div className="lineitem">
                  <span>Response</span>
                  <strong>{result.responseReason || '—'}</strong>
                </div>
              </div>
              <div className="timeline" style={{ marginTop: 16 }}>
                <div className="timeitem">
                  <span className="circle">
                    <IconBox name="check" />
                  </span>
                  <div>
                    <strong>Complaint registered</strong>
                    <small>Reference accepted by BillAvenue</small>
                  </div>
                </div>
                <div className="timeitem">
                  <span className="circle">
                    <IconBox name="clock" />
                  </span>
                  <div>
                    <strong>{result.complaintStatus || 'Awaiting disposition'}</strong>
                    <small>Latest status from the provider</small>
                  </div>
                </div>
              </div>
            </div>
          ) : null}
        </div>

        <div className="card">
          <div className="card-head">
            <h2>Recent tickets</h2>
            <span className="sm">{tickets.length} tracked</span>
          </div>
          {tickets.length === 0 ? (
            <div className="blank">
              <IconBox name="ticket" />
              <h3>No tickets tracked yet</h3>
              <p>Complaints you look up are remembered on this device.</p>
            </div>
          ) : (
            <div className="biller-list">
              {tickets.map((t) => (
                <button
                  key={t.id}
                  className="biller"
                  onClick={() => {
                    setComplaintId(t.id)
                    setResult(null)
                    setError(null)
                  }}
                >
                  <IconBox name="ticket" />
                  <span className="grow">
                    <strong>{t.id}</strong>
                    <small>{t.status}</small>
                  </span>
                  <Badge status={t.status} />
                </button>
              ))}
            </div>
          )}
          <div style={{ marginTop: 16 }}>
            <Notice type="warn">
              Ticket history lives only in this browser. Clearing site data removes it.
            </Notice>
          </div>
        </div>
      </div>
    </div>
  )
}
