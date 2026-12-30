// Date/time helpers — Asia/Kolkata business day, honest relative labels.

const TIME_FMT = new Intl.DateTimeFormat('en-IN', {
  hour: 'numeric',
  minute: '2-digit',
  hour12: true,
  timeZone: 'Asia/Kolkata',
})

const DATE_FMT = new Intl.DateTimeFormat('en-IN', {
  weekday: 'long',
  day: 'numeric',
  month: 'long',
  timeZone: 'Asia/Kolkata',
})

const SHORT_FMT = new Intl.DateTimeFormat('en-IN', {
  day: 'numeric',
  month: 'short',
  hour: 'numeric',
  minute: '2-digit',
  hour12: true,
  timeZone: 'Asia/Kolkata',
})

export function greeting(d = new Date()): string {
  const hour = Number(
    new Intl.DateTimeFormat('en-IN', {
      hour: 'numeric',
      hour12: false,
      timeZone: 'Asia/Kolkata',
    }).format(d),
  )
  if (hour < 12) return 'Good morning'
  if (hour < 17) return 'Good afternoon'
  return 'Good evening'
}

export function dateChip(d = new Date()): string {
  return DATE_FMT.format(d)
}

/** "Today, 11:42 AM" / "Yesterday, 5:32 PM" / "29 Dec, 11:42 AM" (IST). */
export function relativeTime(iso: string | number | Date | null | undefined): string {
  if (iso == null || iso === '') return '—'
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return '—'
  const istDay = new Intl.DateTimeFormat('en-CA', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    timeZone: 'Asia/Kolkata',
  }).format(d)
  const today = new Intl.DateTimeFormat('en-CA', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    timeZone: 'Asia/Kolkata',
  }).format(new Date())
  const yesterday = new Intl.DateTimeFormat('en-CA', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    timeZone: 'Asia/Kolkata',
  }).format(new Date(Date.now() - 86_400_000))
  if (istDay === today) return `Today, ${TIME_FMT.format(d)}`
  if (istDay === yesterday) return `Yesterday, ${TIME_FMT.format(d)}`
  return SHORT_FMT.format(d)
}

/** Day key (YYYY-MM-DD in IST) for grouping/charting. */
export function dayKey(iso: string | number | Date): string {
  return new Intl.DateTimeFormat('en-CA', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    timeZone: 'Asia/Kolkata',
  }).format(new Date(iso))
}

/** Last 7 IST day keys, oldest first: [{key,label}] with Wed..Tue labels. */
export function last7Days(d = new Date()): { key: string; label: string }[] {
  const out: { key: string; label: string }[] = []
  for (let i = 6; i >= 0; i--) {
    const day = new Date(d.getTime() - i * 86_400_000)
    out.push({
      key: dayKey(day),
      label: new Intl.DateTimeFormat('en-US', {
        weekday: 'short',
        timeZone: 'Asia/Kolkata',
      }).format(day),
    })
  }
  return out
}

/** HTML date input value (YYYY-MM-DD) for IST. */
export function dateInputValue(d = new Date()): string {
  return new Intl.DateTimeFormat('en-CA', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    timeZone: 'Asia/Kolkata',
  }).format(d)
}

/**
 * Parses backend timestamps. The primary ObjectMapper keeps
 * WRITE_DATES_AS_TIMESTAMPS on, so LocalDateTime arrives as
 * [y, m, d, h, min, s, nanos]; Transaction.transactionDate is an ISO string.
 */
export function parseBackendDate(
  value: string | number[] | number | null | undefined,
): Date | null {
  if (value == null) return null
  if (Array.isArray(value)) {
    if (value.length < 6) return null
    const [y, m, d, h = 0, min = 0, s = 0, nanos = 0] = value
    const ms = Math.floor(nanos / 1_000_000)
    const date = new Date(y, m - 1, d, h, min, s, ms)
    return Number.isNaN(date.getTime()) ? null : date
  }
  if (typeof value === 'number') {
    const date = new Date(value)
    return Number.isNaN(date.getTime()) ? null : date
  }
  const trimmed = value.trim()
  if (!trimmed) return null
  const date = new Date(trimmed)
  if (Number.isNaN(date.getTime())) {
    // Numeric-array-as-string fallback: "[2026,10,27,15,28,30,243553000]"
    try {
      const parsed: unknown = JSON.parse(trimmed)
      if (Array.isArray(parsed)) return parseBackendDate(parsed as number[])
    } catch {
      /* not parseable */
    }
    return null
  }
  return date
}
