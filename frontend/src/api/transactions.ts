import { apiGet } from './client'
import type { PaymentRecord, Transaction } from './types'

/**
 * GET /api/v2/billavenue/transactions — real payment history (bill_payments).
 * 401 when unauthenticated, 404 for unknown user (legacy quirks, kept).
 */
export function fetchPaymentRecords(): Promise<PaymentRecord[]> {
  return apiGet<PaymentRecord[]>('/api/v2/billavenue/transactions')
}

/** GET /api/v1/transactions/history — own-DB rows; anon → 200 empty list. */
export function fetchTransactionHistory(): Promise<Transaction[]> {
  return apiGet<Transaction[]>('/api/v1/transactions/history')
}

/** GET /api/v1/transactions/search/txn-ref/{txnRefId} — anon → 500 (quirk). */
export function searchByTxnRef(txnRefId: string): Promise<Transaction[]> {
  return apiGet<Transaction[]>(
    `/api/v1/transactions/search/txn-ref/${encodeURIComponent(txnRefId)}`,
  )
}

/** GET /api/v1/transactions/search/request-id/{requestId} — anon → 500 (quirk). */
export function searchByRequestId(requestId: string): Promise<Transaction[]> {
  return apiGet<Transaction[]>(
    `/api/v1/transactions/search/request-id/${encodeURIComponent(requestId)}`,
  )
}
