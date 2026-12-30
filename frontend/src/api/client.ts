// Authenticated transport for the new BBPS backend (slices 0-10).
// Contract: every endpoint returns the ApiResponse envelope
//   { success: boolean, message: string, data: T, error: string | null }
// A 200 with success=false is an ERROR (complaints/validation/prepaid are
// 200-on-error by legacy contract — handoff 9.1: never treat it as success).

export class ApiError extends Error {
  readonly status: number
  readonly serverMessage?: string

  constructor(status: number, message: string, serverMessage?: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.serverMessage = serverMessage
  }
}

export interface Envelope<T> {
  success: boolean
  message: string
  data: T
  error: string | null
}

const BASE: string = (import.meta.env.VITE_API_BASE as string | undefined) ?? ''

export function getToken(): string | null {
  try {
    return localStorage.getItem('ind1ape.token')
  } catch {
    return null
  }
}

function authHeaders(init?: RequestInit): Headers {
  const headers = new Headers(init?.headers)
  headers.set('Accept', 'application/json')
  const token = getToken()
  if (token) headers.set('Authorization', `Bearer ${token}`)
  return headers
}

function safePath(path: string): string {
  if (!path.startsWith('/') || path.startsWith('//')) {
    throw new Error('Invalid API path')
  }
  return path
}

async function toApiError(res: Response): Promise<ApiError> {
  const text = await res.text().catch(() => '')
  let serverMessage: string | undefined
  let envelopeMessage: string | undefined
  if (text) {
    try {
      const parsed = JSON.parse(text) as Partial<Envelope<unknown>>
      if (typeof parsed.message === 'string') envelopeMessage = parsed.message
      if (typeof parsed.error === 'string') serverMessage = parsed.error
    } catch {
      /* non-JSON error body (e.g. empty 500) — status only */
    }
  }
  const message = envelopeMessage || serverMessage || `Request failed (${res.status})`
  return new ApiError(res.status, message, serverMessage)
}

async function readEnvelope<T>(res: Response): Promise<T> {
  if (!res.ok) throw await toApiError(res)
  const text = await res.text()
  if (!text) throw new ApiError(res.status, 'Empty response from server')
  let parsed: Envelope<T>
  try {
    parsed = JSON.parse(text) as Envelope<T>
  } catch {
    throw new ApiError(res.status, 'Malformed response from server')
  }
  if (parsed && parsed.success === false) {
    // 200-on-error routes land here: business failure with HTTP 200.
    throw new ApiError(res.status, parsed.message || parsed.error || 'Request failed', parsed.error ?? undefined)
  }
  return parsed.data as T
}

async function request<T>(
  method: 'GET' | 'POST' | 'PUT' | 'DELETE',
  path: string,
  body?: unknown,
): Promise<T> {
  const init: RequestInit = {
    method,
    headers: authHeaders(
      body === undefined ? undefined : { headers: { 'Content-Type': 'application/json' } },
    ),
    cache: 'no-store',
    credentials: 'same-origin',
  }
  if (body !== undefined) {
    init.headers = new Headers(init.headers)
    ;(init.headers as Headers).set('Content-Type', 'application/json')
    init.body = JSON.stringify(body)
  }
  let res: Response
  try {
    res = await fetch(safePath(BASE + path), init)
  } catch {
    throw new ApiError(0, 'Network error — check your connection')
  }
  return readEnvelope<T>(res)
}

export function apiGet<T>(path: string): Promise<T> {
  return request<T>('GET', path)
}

export function apiPost<T>(path: string, body?: unknown): Promise<T> {
  return request<T>('POST', path, body)
}

export function apiPut<T>(path: string, body?: unknown): Promise<T> {
  return request<T>('PUT', path, body)
}

export function apiDelete<T>(path: string): Promise<T> {
  return request<T>('DELETE', path)
}
