import { apiGet, apiPost } from './client'
import type {
  ComplaintDisposition,
  ComplaintRegistrationRequest,
  ComplaintRegistrationResponse,
  ComplaintTrackingRequest,
  ComplaintTrackingResponse,
} from './types'

/** GET /api/v1/billavenue/complaints/dispositions — doc 3016–3043 list. */
export function fetchDispositions(): Promise<ComplaintDisposition[]> {
  return apiGet<ComplaintDisposition[]>('/api/v1/billavenue/complaints/dispositions')
}

/** POST /api/v1/billavenue/complaints/register — 200-on-error (legacy quirk). */
export function registerComplaint(
  body: ComplaintRegistrationRequest,
): Promise<ComplaintRegistrationResponse> {
  return apiPost<ComplaintRegistrationResponse>(
    '/api/v1/billavenue/complaints/register',
    body,
  )
}

/** POST /api/v1/billavenue/complaints/track — 200-on-error. */
export function trackComplaint(
  body: ComplaintTrackingRequest,
): Promise<ComplaintTrackingResponse> {
  return apiPost<ComplaintTrackingResponse>('/api/v1/billavenue/complaints/track', body)
}

/** GET /api/v1/billavenue/complaints/track/{complaintId} — 200-on-error. */
export function trackComplaintById(
  complaintId: string,
): Promise<ComplaintTrackingResponse> {
  return apiGet<ComplaintTrackingResponse>(
    `/api/v1/billavenue/complaints/track/${encodeURIComponent(complaintId)}`,
  )
}
