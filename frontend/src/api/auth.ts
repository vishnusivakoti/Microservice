import { apiGet, apiPost, apiPut, getToken } from './client'

/** POST /api/v1/auth/register — ApiResponse<LoginResponse> */
export interface RegisterRequest {
  name: string
  email: string
  phoneNumber: string
  password: string
  aadhaar: string
  pan: string
}

/** POST /api/v1/auth/login — ApiResponse<LoginResponse> */
export interface LoginRequest {
  email: string
  password: string
}

/** LoginResponse (backend dto/LoginResponse). */
export interface LoginResponse {
  token: string
  userId: number
  name: string
  email: string
}

/** GET/PUT /api/v1/users/{userId} — ApiResponse<User> (entity serialization). */
export interface User {
  id: number
  name: string
  email: string
  phoneNumber?: string
  aadhaar?: string
  pan?: string
  role?: string
  createdAt?: string
  [key: string]: unknown
}

export function register(body: RegisterRequest): Promise<LoginResponse> {
  return apiPost<LoginResponse>('/api/v1/auth/register', body)
}

export function login(body: LoginRequest): Promise<LoginResponse> {
  return apiPost<LoginResponse>('/api/v1/auth/login', body)
}

export function fetchUser(userId: number): Promise<User> {
  return apiGet<User>(`/api/v1/users/${userId}`)
}

export function updateUser(userId: number, body: Partial<User>): Promise<User> {
  return apiPut<User>(`/api/v1/users/${userId}`, body)
}

export function isAuthenticated(): boolean {
  return getToken() != null
}
