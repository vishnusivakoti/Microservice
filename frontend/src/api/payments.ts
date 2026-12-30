import { apiGet, apiPost } from './client'
import type {
  BillFetchRequest,
  BillFetchResponse,
  BillPaymentRequest,
  BillPaymentResponse,
  BillValidationRequest,
  BillValidationResponse,
  Ccf1PreviewResponse,
  GeneratePaymentRequest,
  TransactionStatusRequest,
  TransactionStatusResponse,
} from './types'

/** POST /api/v1/billavenue/bill-fetch — cached NOT_SUPPORTED biller → 400. */
export function billFetch(body: BillFetchRequest): Promise<BillFetchResponse> {
  return apiPost<BillFetchResponse>('/api/v1/billavenue/bill-fetch', body)
}

/** POST /api/v1/billavenue/bill-validation — 200-on-error (CU failures). */
export function billValidate(body: BillValidationRequest): Promise<BillValidationResponse> {
  return apiPost<BillValidationResponse>('/api/v1/billavenue/bill-validation', body)
}

/** POST /api/v1/billavenue/ccf1-preview — { billerId, amount(paise) }. */
export function ccf1Preview(billerId: string, amountPaise: number): Promise<Ccf1PreviewResponse> {
  return apiPost<Ccf1PreviewResponse>('/api/v1/billavenue/ccf1-preview', {
    billerId,
    amount: amountPaise,
  })
}

/** POST /api/v2/billavenue/generate-payment-request — server builds the exact BillPaymentRequest (CCF1 auto-calc, paidAmount, tags). */
export function generatePaymentRequest(
  body: GeneratePaymentRequest,
): Promise<BillPaymentRequest> {
  return apiPost<BillPaymentRequest>(
    '/api/v2/billavenue/generate-payment-request',
    body,
  )
}

/** POST /api/v2/billavenue/bill-payment — 💰 money; responseCode "000" = success. */
export function billPayment(body: BillPaymentRequest): Promise<BillPaymentResponse> {
  return apiPost<BillPaymentResponse>('/api/v2/billavenue/bill-payment', body)
}

/** POST /api/v1/billavenue/transaction-status — upstream status inquiry. */
export function transactionStatus(
  body: TransactionStatusRequest,
): Promise<TransactionStatusResponse> {
  return apiPost<TransactionStatusResponse>('/api/v1/billavenue/transaction-status', body)
}

/** GET /api/v1/billavenue/transaction-status/{trackType}/{trackValue}. */
export function transactionStatusByRef(
  trackType: TransactionStatusRequest['trackType'],
  trackValue: string,
): Promise<TransactionStatusResponse> {
  return apiGet<TransactionStatusResponse>(
    `/api/v1/billavenue/transaction-status/${trackType}/${encodeURIComponent(trackValue)}`,
  )
}
