import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useId,
  useRef,
  useState,
  type ButtonHTMLAttributes,
  type ReactNode,
} from 'react'
import { glyphs, type IconName, type IconTone } from './icons'

/* ------------------------------------------------------------------ Icon */

export function Icon({
  name,
  className = '',
  size,
  label,
}: {
  name: IconName
  className?: string
  size?: string | number
  label?: string
}) {
  return (
    <svg
      className={`ico ${className}`.trim()}
      viewBox="0 0 24 24"
      width={size}
      height={size}
      fill="none"
      stroke="currentColor"
      strokeWidth={1.75}
      strokeLinecap="round"
      strokeLinejoin="round"
      role={label ? 'img' : undefined}
      aria-label={label}
      aria-hidden={label ? undefined : true}
      focusable="false"
      style={size ? { width: size, height: size } : undefined}
    >
      {glyphs[name] ?? glyphs.receipt}
    </svg>
  )
}

export function IconBox({
  name,
  tone = '',
  className = '',
}: {
  name: IconName
  tone?: IconTone | ''
  className?: string
}) {
  return (
    <span className={`iconbox ${tone} ${className}`.trim()}>
      <Icon name={name} />
    </span>
  )
}

/* ---------------------------------------------------------------- Button */

type BtnKind =
  | ''
  | 'cyan'
  | 'secondary'
  | 'ghost'
  | 'dark'
  | 'full'
  | 'small'

export function Button({
  kind = '',
  icon,
  children,
  className = '',
  loading = false,
  ...rest
}: ButtonHTMLAttributes<HTMLButtonElement> & {
  kind?: BtnKind | string
  icon?: IconName
  loading?: boolean
}) {
  return (
    <button
      {...rest}
      className={`btn ${kind} ${className}`.trim()}
      disabled={rest.disabled || loading}
      aria-busy={loading || undefined}
    >
      {loading ? <span className="loader small" aria-hidden="true" /> : icon ? <Icon name={icon} /> : null}
      {children}
    </button>
  )
}

export function LinkButton({
  children,
  icon,
  className = '',
  ...rest
}: ButtonHTMLAttributes<HTMLButtonElement> & { icon?: IconName }) {
  return (
    <button {...rest} className={`link ${className}`.trim()}>
      {icon ? <Icon name={icon} /> : null}
      {children}
    </button>
  )
}

/* ---------------------------------------------------------------- Badge */

const BADGE_CLASS: Record<string, string> = {
  Success: '',
  success: '',
  SUCCESS: '',
  Pending: 'pending',
  pending: 'pending',
  PENDING: 'pending',
  'In review': 'pending',
  Failed: 'failed',
  failed: 'failed',
  FAILED: 'failed',
  Open: 'neutral',
  open: 'neutral',
}

export function statusLabel(status: string | null | undefined): string {
  if (!status) return '—'
  const s = status.trim()
  const map: Record<string, string> = {
    SUCCESS: 'Success',
    PENDING: 'Pending',
    FAILED: 'Failed',
    Open: 'Open',
    'In review': 'In review',
  }
  return map[s] ?? s
}

export function Badge({ status }: { status: string | null | undefined }) {
  const label = statusLabel(status)
  const cls = BADGE_CLASS[label] ?? BADGE_CLASS[status ?? ''] ?? 'neutral'
  return <span className={`badge ${cls}`}>{label}</span>
}

/* --------------------------------------------------------------- Notice */

export function Notice({
  type = '',
  children,
}: {
  type?: '' | 'warn'
  children: ReactNode
}) {
  return (
    <div className={`notice ${type}`.trim()}>
      <Icon name={type === 'warn' ? 'alert' : 'info'} />
      <span>{children}</span>
    </div>
  )
}

/* ----------------------------------------------------------- Form field */

export function Field({
  label,
  hint,
  error,
  className = '',
  ...rest
}: React.InputHTMLAttributes<HTMLInputElement> & {
  label: string
  hint?: string
  error?: string
}) {
  const id = useId()
  const describedBy = error ? `${id}-error` : hint ? `${id}-hint` : undefined
  return (
    <div className={`field ${className}`.trim()}>
      <label htmlFor={id}>{label}</label>
      <input
        {...rest}
        id={id}
        aria-invalid={error ? true : undefined}
        aria-describedby={describedBy}
      />
      {hint && !error ? (
        <span className="hint" id={`${id}-hint`}>
          {hint}
        </span>
      ) : null}
      {error ? (
        <span className="field-error" id={`${id}-error`} role="alert">
          {error}
        </span>
      ) : null}
    </div>
  )
}

export function SelectField({
  label,
  hint,
  error,
  options,
  className = '',
  ...rest
}: React.SelectHTMLAttributes<HTMLSelectElement> & {
  label: string
  hint?: string
  error?: string
  options: { value: string; label: string }[]
}) {
  const id = useId()
  return (
    <div className={`field ${className}`.trim()}>
      <label htmlFor={id}>{label}</label>
      <select
        {...rest}
        id={id}
        aria-invalid={error ? true : undefined}
        aria-describedby={error ? `${id}-error` : undefined}
      >
        {options.map((o) => (
          <option key={o.value} value={o.value}>
            {o.label}
          </option>
        ))}
      </select>
      {error ? (
        <span className="field-error" id={`${id}-error`} role="alert">
          {error}
        </span>
      ) : null}
    </div>
  )
}

export function PasswordField({
  label,
  error,
  className = '',
  ...rest
}: React.InputHTMLAttributes<HTMLInputElement> & { label: string; error?: string }) {
  const id = useId()
  const [visible, setVisible] = useState(false)
  return (
    <div className={`field ${className}`.trim()}>
      <label htmlFor={id}>{label}</label>
      <div className="pw-wrap">
        <input
          {...rest}
          id={id}
          type={visible ? 'text' : 'password'}
          aria-invalid={error ? true : undefined}
          aria-describedby={error ? `${id}-error` : undefined}
        />
        <button
          type="button"
          className="pw-toggle"
          onClick={() => setVisible((v) => !v)}
          aria-label={visible ? 'Hide password' : 'Show password'}
        >
          <Icon name={visible ? 'eyeoff' : 'eye'} />
        </button>
      </div>
      {error ? (
        <span className="field-error" id={`${id}-error`} role="alert">
          {error}
        </span>
      ) : null}
    </div>
  )
}

/* ------------------------------------------------------------- Feedback */

export function Spinner({ title, sub }: { title: string; sub?: string }) {
  return (
    <div className="loading-panel" aria-live="polite">
      <div>
        <div className="loader" />
        <h3>{title}</h3>
        {sub ? <p className="muted">{sub}</p> : null}
        <div className="skeleton" style={{ width: 160, height: 10, margin: '16px auto 0' }} />
      </div>
    </div>
  )
}

export function Skeleton({ style }: { style?: React.CSSProperties }) {
  return <div className="skeleton" style={{ height: 16, borderRadius: 8, ...style }} />
}

export function EmptyState({
  icon = 'search',
  title,
  children,
}: {
  icon?: IconName
  title: string
  children?: ReactNode
}) {
  return (
    <div className="blank">
      <IconBox name={icon} />
      <h3>{title}</h3>
      {children ? <p>{children}</p> : null}
    </div>
  )
}

export function Unavailable({ title, children }: { title: string; children: ReactNode }) {
  return (
    <div className="unavailable" role="status">
      <strong>{title}</strong>
      {children}
    </div>
  )
}

/* ---------------------------------------------------------------- Modal */

export function Modal({
  title,
  onClose,
  lg = false,
  children,
}: {
  title: string
  onClose: () => void
  lg?: boolean
  children: ReactNode
}) {
  const ref = useRef<HTMLElement | null>(null)
  const opener = useRef<Element | null>(null)

  useEffect(() => {
    opener.current = document.activeElement
    const previousOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    const first = ref.current?.querySelector<HTMLElement>(
      'button, [href], input, select, textarea, [tabindex]:not([tabindex="-1"])',
    )
    first?.focus()
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.stopPropagation()
        onClose()
      }
      if (e.key === 'Tab' && ref.current) {
        const focusables = ref.current.querySelectorAll<HTMLElement>(
          'button, [href], input, select, textarea, [tabindex]:not([tabindex="-1"])',
        )
        if (!focusables.length) return
        const firstEl = focusables[0]
        const lastEl = focusables[focusables.length - 1]
        if (e.shiftKey && document.activeElement === firstEl) {
          e.preventDefault()
          lastEl.focus()
        } else if (!e.shiftKey && document.activeElement === lastEl) {
          e.preventDefault()
          firstEl.focus()
        }
      }
    }
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('keydown', onKey)
      document.body.style.overflow = previousOverflow
      if (opener.current instanceof HTMLElement) opener.current.focus()
    }
  }, [onClose])

  return (
    <div
      className="overlay"
      onMouseDown={(e) => {
        if (e.target === e.currentTarget) onClose()
      }}
    >
      <section
        className={`modal ${lg ? 'modal-lg' : ''}`.trim()}
        role="dialog"
        aria-modal="true"
        aria-label={title}
        ref={ref as React.RefObject<HTMLElement>}
      >
        <div className="modalhead">
          <h2>{title}</h2>
          <button className="close" onClick={onClose} aria-label="Close">
            <Icon name="x" />
          </button>
        </div>
        {children}
      </section>
    </div>
  )
}

/* ---------------------------------------------------------------- Toast */

interface ToastState {
  id: number
  message: string
}

const ToastContext = createContext<{ toast: (message: string) => void } | null>(null)

export function ToastHost({ children }: { children: ReactNode }) {
  const [current, setCurrent] = useState<ToastState | null>(null)
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null)

  const toast = useCallback((message: string) => {
    if (timer.current) clearTimeout(timer.current)
    const id = Date.now()
    setCurrent({ id, message })
    timer.current = setTimeout(() => {
      setCurrent((c) => (c && c.id === id ? null : c))
    }, 3500)
  }, [])

  useEffect(() => () => { if (timer.current) clearTimeout(timer.current) }, [])

  return (
    <ToastContext.Provider value={{ toast }}>
      {children}
      <div id="toast" role="status" aria-live="polite">
        {current ? (
          <div className="toast" key={current.id}>
            <Icon name="checkcircle" />
            <span>{current.message}</span>
          </div>
        ) : null}
      </div>
    </ToastContext.Provider>
  )
}

export function useToast(): (message: string) => void {
  const ctx = useContext(ToastContext)
  if (!ctx) throw new Error('useToast must be used within ToastHost')
  return ctx.toast
}

/* -------------------------------------------------------------- Stepper */

export function Stepper({ steps, active }: { steps: string[]; active: number }) {
  return (
    <div className="steps">
      {steps.map((t, i) => (
        <div
          key={t}
          className={`step ${i === active ? 'active' : i < active ? 'done' : ''}`.trim()}
          aria-current={i === active ? 'step' : undefined}
        >
          <span>{i < active ? <Icon name="check" /> : i + 1}</span>
          {t}
        </div>
      ))}
    </div>
  )
}

/* ------------------------------------------------------------ Page head */

export function PageHead({
  title,
  sub,
  extra,
}: {
  title: ReactNode
  sub?: ReactNode
  extra?: ReactNode
}) {
  return (
    <div className="page-head">
      <div>
        <h1>{title}</h1>
        {sub ? <p>{sub}</p> : null}
      </div>
      {extra}
    </div>
  )
}

export function LineItem({
  label,
  children,
  strong = true,
}: {
  label: string
  children: ReactNode
  strong?: boolean
}) {
  return (
    <div className="lineitem">
      <span>{label}</span>
      <strong style={strong ? undefined : { fontWeight: 400 }}>{children}</strong>
    </div>
  )
}

/* --------------------------------------------------------- Brand pieces */

export function BrandMark() {
  return (
    <span className="brand-mark">
      <Icon name="logo" />
    </span>
  )
}

export function BrandWord() {
  return (
    <>
      <span className="brandword">
        ind1<strong>ape</strong>
      </span>
      <div className="brand-caption">RETAILER NETWORK</div>
    </>
  )
}

export function Connect() {
  return (
    <div className="brandconnect">
      <Icon name="link" />
      <span>
        Bharat <strong>Connect</strong>
      </span>
    </div>
  )
}
