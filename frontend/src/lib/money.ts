// INR formatting — Indian grouping, two decimals, NaN-safe (handoff 9.1).
// Amounts from the backend are strings (paise or rupees per route); we never
// fabricate a value: unavailable renders as an em dash, never ₹0 or NaN.

const inr = new Intl.NumberFormat('en-IN', {
  style: 'currency',
  currency: 'INR',
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
})

export function money(value: number | string | null | undefined): string {
  if (value == null || value === '') return '—'
  const n = typeof value === 'string' ? Number(value.trim()) : value
  if (!Number.isFinite(n)) return '—'
  return inr.format(n)
}

/** Wallet hero split: "₹24,850" + paise ".75" for the smaller paise span. */
export function amountParts(value: number | string | null | undefined): {
  whole: string
  paise: string | null
} {
  const formatted = money(value)
  if (formatted === '—') return { whole: '—', paise: null }
  const idx = formatted.lastIndexOf('.')
  if (idx < 0) return { whole: formatted, paise: null }
  return { whole: formatted.slice(0, idx), paise: formatted.slice(idx + 1) }
}

/** Masked balance for the privacy toggle. */
export const MASKED_BALANCE = '₹••,•••.••'
export const MASKED_BALANCE_SHORT = '₹••••••'
