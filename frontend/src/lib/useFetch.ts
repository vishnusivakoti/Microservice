import { useCallback, useEffect, useRef, useState } from 'react'
import { ApiError } from '../api/client'

interface FetchState<T> {
  data: T | null
  error: ApiError | null
  loading: boolean
}

/**
 * Minimal read hook: safe reads only (handoff 9.1 — cancel on route change,
 * no mutation retries). `fn` must be a stable API function; `deps` controls
 * refetch (same semantics as useEffect deps).
 */
export function useFetch<T>(
  fn: () => Promise<T>,
  deps: React.DependencyList,
): FetchState<T> & { reload: () => void } {
  const [state, setState] = useState<FetchState<T>>({
    data: null,
    error: null,
    loading: true,
  })
  const [nonce, setNonce] = useState(0)
  const alive = useRef(true)
  const fnRef = useRef(fn)
  fnRef.current = fn

  useEffect(() => {
    alive.current = true
    let cancelled = false
    setState((s) => ({ ...s, loading: true, error: null }))
    fnRef
      .current()
      .then((data) => {
        if (!cancelled) setState({ data, error: null, loading: false })
      })
      .catch((err: unknown) => {
        if (cancelled) return
        const apiError =
          err instanceof ApiError
            ? err
            : new ApiError(0, 'Something went wrong while loading')
        setState({ data: null, error: apiError, loading: false })
      })
    return () => {
      cancelled = true
      alive.current = false
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...deps, nonce])

  const reload = useCallback(() => setNonce((n) => n + 1), [])

  return { ...state, reload }
}
