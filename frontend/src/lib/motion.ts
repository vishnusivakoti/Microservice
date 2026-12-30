import { useEffect, useRef, useState } from 'react'

/** True when the user prefers reduced motion. */
export function useReducedMotion(): boolean {
  const [reduced, setReduced] = useState(
    () =>
      typeof window !== 'undefined' &&
      window.matchMedia('(prefers-reduced-motion: reduce)').matches,
  )
  useEffect(() => {
    const mq = window.matchMedia('(prefers-reduced-motion: reduce)')
    const onChange = () => setReduced(mq.matches)
    mq.addEventListener('change', onChange)
    return () => mq.removeEventListener('change', onChange)
  }, [])
  return reduced
}

/**
 * Plays dashboard motion (`.motion-play` + count-up) once when the element
 * first becomes visible — port of the reference IntersectionObserver logic.
 */
export function useMotionPlay<T extends HTMLElement>() {
  const ref = useRef<T | null>(null)
  const played = useRef(false)
  const reduced = useReducedMotion()

  useEffect(() => {
    const el = ref.current
    if (!el || played.current) return
    const play = () => {
      if (played.current || !el.isConnected) return
      played.current = true
      el.classList.add('motion-play')
      if (reduced) return
      for (const number of el.querySelectorAll<HTMLElement>('[data-metric]')) {
        const target = Number(number.dataset.metric)
        const suffix = number.dataset.suffix ?? ''
        if (!Number.isFinite(target)) continue
        const duration = 560
        const begin = performance.now()
        number.textContent = `0${suffix}`
        const tick = (now: number) => {
          if (!number.isConnected) return
          const progress = Math.min((now - begin) / duration, 1)
          const eased = 1 - Math.pow(1 - progress, 3)
          number.textContent = `${Math.round(target * eased)}${suffix}`
          if (progress < 1) requestAnimationFrame(tick)
        }
        requestAnimationFrame(tick)
      }
    }
    if (reduced || !('IntersectionObserver' in window)) {
      play()
      return
    }
    const io = new IntersectionObserver(
      (entries) => {
        for (const e of entries) {
          if (e.isIntersecting) {
            play()
            io.disconnect()
          }
        }
      },
      { threshold: 0.15 },
    )
    io.observe(el)
    return () => io.disconnect()
  }, [reduced])

  return ref
}

/** Debounce a value (search inputs, 250–350ms per handoff 8.8). */
export function useDebounced<T>(value: T, delay = 300): T {
  const [debounced, setDebounced] = useState(value)
  useEffect(() => {
    const t = setTimeout(() => setDebounced(value), delay)
    return () => clearTimeout(t)
  }, [value, delay])
  return debounced
}
