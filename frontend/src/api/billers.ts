import { apiGet, apiPost } from './client'
import type {
  BillerCategory,
  BillerDetail,
  BillerMdmInfo,
  BillerSummary,
  PlanPullResponse,
} from './types'

/** GET /api/v1/billavenue/biller-categories — 28 seeded categories, sort order. */
export function fetchCategories(): Promise<BillerCategory[]> {
  return apiGet<BillerCategory[]>('/api/v1/billavenue/biller-categories')
}

/** GET /api/v1/billavenue/biller-info/full — list + 4 MDM flags + inputParams. */
export function fetchBillersFull(): Promise<BillerDetail[]> {
  return apiGet<BillerDetail[]>('/api/v1/billavenue/biller-info/full')
}

/** GET /api/v1/billavenue/biller-info/{billerId} — raw MDM detail incl. the
 *  structured interchangeFeeCCF1 fee block (remediation guide §5/P1). */
export function fetchBillerInfo(billerId: string): Promise<BillerMdmInfo> {
  return apiGet<BillerMdmInfo>(`/api/v1/billavenue/biller-info/${encodeURIComponent(billerId)}`)
}

/** GET /api/v1/billavenue/plan-pull/{billerId} — provider plan catalogue.
 *  Deliberately NOT 200-on-error: failures arrive as HTTP 400 (legacy no-catch). */
export function fetchPlans(billerId: string): Promise<PlanPullResponse> {
  return apiGet<PlanPullResponse>(`/api/v1/billavenue/plan-pull/${encodeURIComponent(billerId)}`)
}

/** POST /api/v1/billavenue/biller-info/add — { billerId } exactly 14 chars. */
export function addBiller(billerId: string): Promise<BillerSummary> {
  return apiPost<BillerSummary>('/api/v1/billavenue/biller-info/add', { billerId })
}
