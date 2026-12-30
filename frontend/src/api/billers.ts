import { apiGet, apiPost } from './client'
import type {
  BillerCategory,
  BillerDetail,
  BillerSummary,
} from './types'

/** GET /api/v1/billavenue/biller-categories — 28 seeded categories, sort order. */
export function fetchCategories(): Promise<BillerCategory[]> {
  return apiGet<BillerCategory[]>('/api/v1/billavenue/biller-categories')
}

/** GET /api/v1/billavenue/biller-info/full — list + 4 MDM flags + inputParams. */
export function fetchBillersFull(): Promise<BillerDetail[]> {
  return apiGet<BillerDetail[]>('/api/v1/billavenue/biller-info/full')
}

/** GET /api/v1/billavenue/biller-info/{billerId} — raw MDM detail. */
export function fetchBillerInfo(billerId: string): Promise<unknown> {
  return apiGet<unknown>(`/api/v1/billavenue/biller-info/${encodeURIComponent(billerId)}`)
}

/** POST /api/v1/billavenue/biller-info/add — { billerId } exactly 14 chars. */
export function addBiller(billerId: string): Promise<BillerSummary> {
  return apiPost<BillerSummary>('/api/v1/billavenue/biller-info/add', { billerId })
}
