import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react'
import * as authApi from '../api/auth'
import type { LoginResponse, User } from '../api/auth'

interface AuthState {
  token: string | null
  userId: number | null
  name: string | null
  email: string | null
  user: User | null
  ready: boolean
  signIn: (email: string, password: string) => Promise<LoginResponse>
  signUp: (body: authApi.RegisterRequest) => Promise<LoginResponse>
  refreshUser: () => Promise<void>
  signOut: () => void
}

const TOKEN_KEY = 'ind1ape.token'
const USER_KEY = 'ind1ape.user'

const AuthContext = createContext<AuthState | null>(null)

interface StoredSession {
  userId: number
  name: string
  email: string
}

function readStored(): StoredSession | null {
  try {
    const raw = localStorage.getItem(USER_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw) as StoredSession
    if (typeof parsed.userId !== 'number') return null
    return parsed
  } catch {
    return null
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setToken] = useState<string | null>(() => {
    try {
      return localStorage.getItem(TOKEN_KEY)
    } catch {
      return null
    }
  })
  const [session, setSession] = useState<StoredSession | null>(readStored)
  const [user, setUser] = useState<User | null>(null)
  const [ready, setReady] = useState(false)

  const persist = useCallback((res: LoginResponse) => {
    try {
      localStorage.setItem(TOKEN_KEY, res.token)
      localStorage.setItem(
        USER_KEY,
        JSON.stringify({ userId: res.userId, name: res.name, email: res.email }),
      )
    } catch {
      /* storage unavailable — session stays in memory */
    }
    setToken(res.token)
    setSession({ userId: res.userId, name: res.name, email: res.email })
    setUser(null)
  }, [])

  const signIn = useCallback(
    async (email: string, password: string) => {
      const res = await authApi.login({ email, password })
      persist(res)
      return res
    },
    [persist],
  )

  const signUp = useCallback(
    async (body: authApi.RegisterRequest) => {
      const res = await authApi.register(body)
      persist(res)
      return res
    },
    [persist],
  )

  const refreshUser = useCallback(async () => {
    if (!session) return
    try {
      const u = await authApi.fetchUser(session.userId)
      setUser(u)
    } catch {
      /* profile read is non-critical; keep last known */
    }
  }, [session])

  useEffect(() => {
    void refreshUser().finally(() => setReady(true))
  }, [refreshUser])

  const signOut = useCallback(() => {
    try {
      localStorage.removeItem(TOKEN_KEY)
      localStorage.removeItem(USER_KEY)
    } catch {
      /* ignore */
    }
    setToken(null)
    setSession(null)
    setUser(null)
  }, [])

  const value = useMemo<AuthState>(
    () => ({
      token,
      userId: session?.userId ?? null,
      name: session?.name ?? null,
      email: session?.email ?? null,
      user,
      ready,
      signIn,
      signUp,
      refreshUser,
      signOut,
    }),
    [token, session, user, ready, signIn, signUp, refreshUser, signOut],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used within AuthProvider')
  return ctx
}
