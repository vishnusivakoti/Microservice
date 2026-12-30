import { useEffect, useState } from 'react'
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../../auth/context'
import {
  BrandMark,
  BrandWord,
  EmptyState,
  Icon,
  IconBox,
  Modal,
} from '../../design/components'
import { categoryMeta } from '../../lib/categories'
import { useFetch } from '../../lib/useFetch'
import { fetchCategories } from '../../api/billers'
import { money } from '../../lib/money'

const NAV_ITEMS: { to: string; icon: Parameters<typeof Icon>[0]['name']; label: string; end?: boolean }[] = [
  { to: '/app', icon: 'home', label: 'Overview', end: true },
  { to: '/app/bills', icon: 'receipt', label: 'Pay bills' },
  { to: '/app/aeps', icon: 'fingerprint', label: 'AEPS' },
  { to: '/app/wallet', icon: 'wallet', label: 'Wallet' },
  { to: '/app/transactions', icon: 'swap', label: 'Transactions' },
]

const HELP_ITEMS = [
  { to: '/app/support', icon: 'headset' as const, label: 'Support' },
  { to: '/app/tickets', icon: 'ticket' as const, label: 'Track tickets' },
]

const MOBILE_ITEMS: { to: string; icon: Parameters<typeof Icon>[0]['name']; label: string; end?: boolean }[] = [
  { to: '/app', icon: 'home', label: 'Home', end: true },
  { to: '/app/bills', icon: 'receipt', label: 'Bills' },
  { to: '/app/aeps', icon: 'fingerprint', label: 'AEPS' },
  { to: '/app/transactions', icon: 'swap', label: 'Activity' },
]

const CRUMBS: Record<string, string> = {
  '/app': 'Overview',
  '/app/bills': 'Pay bills',
  '/app/wallet': 'Wallet',
  '/app/aeps': 'AEPS',
  '/app/transactions': 'Transactions',
  '/app/support': 'Support',
  '/app/tickets': 'Track tickets',
  '/app/account': 'Account',
}

function crumbFor(pathname: string): string {
  if (pathname.startsWith('/app/bills/')) return 'Pay bills'
  return CRUMBS[pathname] ?? 'Overview'
}

function titleFor(pathname: string): string {
  return `${crumbFor(pathname)} | Ind1ape`
}

export default function AppLayout() {
  const location = useLocation()
  const navigate = useNavigate()
  const { name, signOut } = useAuth()
  const [searchOpen, setSearchOpen] = useState(false)
  const [notificationsOpen, setNotificationsOpen] = useState(false)
  const [moreOpen, setMoreOpen] = useState(false)
  const [query, setQuery] = useState('')

  const categories = useFetch(fetchCategories, [])
  const crumb = crumbFor(location.pathname)

  useEffect(() => {
    document.title = titleFor(location.pathname)
    window.scrollTo({ top: 0, behavior: 'instant' as ScrollBehavior })
  }, [location.pathname])

  const initials = (name ?? 'R').trim().charAt(0).toUpperCase() || 'R'
  const filtered = (categories.data ?? []).filter((c) =>
    c.categoryName.toLowerCase().includes(query.trim().toLowerCase()),
  )

  const closeAll = () => {
    setSearchOpen(false)
    setNotificationsOpen(false)
    setMoreOpen(false)
  }

  return (
    <>
      <a className="skip-link" href="#main-content">
        Skip to content
      </a>

      <aside className="sidebar">
        <button
          className="brand"
          onClick={() => navigate('/app')}
          aria-label="Ind1ape dashboard"
        >
          <BrandMark />
          <span>
            <BrandWord />
          </span>
        </button>
        <div className="navgroup">
          <div className="navlabel">WORKSPACE</div>
          {NAV_ITEMS.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.end}
              className={({ isActive }) => `navlink ${isActive ? 'active' : ''}`.trim()}
              aria-label={item.label}
            >
              <Icon name={item.icon} />
              <span>{item.label}</span>
            </NavLink>
          ))}
        </div>
        <div className="navgroup">
          <div className="navlabel">HELP &amp; SUPPORT</div>
          {HELP_ITEMS.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              className={({ isActive }) => `navlink ${isActive ? 'active' : ''}`.trim()}
              aria-label={item.label}
            >
              <Icon name={item.icon} />
              <span>{item.label}</span>
            </NavLink>
          ))}
        </div>
        <div className="sidebar-foot">
          <div className="device">
            <IconBox name="fingerprint" tone="green" />
            <div>
              <strong>Biometric device</strong>
              <span>Not connected</span>
            </div>
          </div>
          <NavLink
            to="/app/account"
            className={({ isActive }) => `navlink ${isActive ? 'active' : ''}`.trim()}
          >
            <Icon name="user" />
            <span>My account</span>
          </NavLink>
        </div>
      </aside>

      <div className="workspace">
        <header className="topbar">
          <div className="mobile-brand">
            <button
              className="brand"
              onClick={() => navigate('/app')}
              aria-label="Ind1ape dashboard"
            >
              <BrandMark />
              <span>
                <BrandWord />
              </span>
            </button>
          </div>
          <div className="crumb">
            <Icon name="home" />
            <span>Retailer workspace</span>
            <span style={{ color: '#a6b4bf' }}>/</span>
            <strong>{crumb}</strong>
          </div>
          <div className="top-right">
            <button
              className="top-search"
              onClick={() => setSearchOpen(true)}
              aria-label="Search services"
            >
              <Icon name="search" />
              <span>Search services</span>
            </button>
            <button
              className="top-balance"
              onClick={() => navigate('/app/wallet')}
              aria-label="Wallet balance"
            >
              <Icon name="wallet" />
              {money(null)}
            </button>
            <button
              className="round-button notification"
              onClick={() => setNotificationsOpen(true)}
              aria-label="Notifications"
            >
              <Icon name="bell" />
            </button>
            <button
              className="avatar"
              onClick={() => navigate('/app/account')}
              aria-label="My account"
            >
              {initials}
            </button>
          </div>
        </header>
        <main className="content" id="main-content">
          <div className="page" key={location.pathname}>
            <Outlet />
          </div>
        </main>
      </div>

      <nav className="mobile-nav" aria-label="Mobile navigation">
        {MOBILE_ITEMS.map((item) => (
          <NavLink
            key={item.to}
            to={item.to}
            end={item.end}
            className={({ isActive }) => (isActive ? 'active' : undefined)}
          >
            <Icon name={item.icon} />
            {item.label}
          </NavLink>
        ))}
        <button onClick={() => setMoreOpen(true)}>
          <Icon name="menu" />
          More
        </button>
      </nav>

      {searchOpen ? (
        <Modal title="Find a service" onClose={closeAll}>
          <div className="searchfield">
            <Icon name="search" />
            <input
              placeholder="Search bill categories"
              aria-label="Search all bill categories"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              autoFocus
            />
          </div>
          <div
            className="services catalog"
            style={{ marginTop: 14, gridTemplateColumns: 'repeat(3, 1fr)' }}
          >
            {filtered.slice(0, 9).map((c, i) => {
              const meta = categoryMeta(c.categoryName)
              return (
                <button
                  key={c.categoryName}
                  className="service"
                  style={{ ['--i' as string]: i }}
                  onClick={() => {
                    closeAll()
                    navigate(`/app/bills/${encodeURIComponent(c.categoryName)}`)
                  }}
                >
                  <IconBox name={meta.icon} tone={meta.tone} />
                  <strong>{c.categoryName}</strong>
                </button>
              )
            })}
          </div>
          {filtered.length === 0 ? <p className="muted">No matching service.</p> : null}
        </Modal>
      ) : null}

      {notificationsOpen ? (
        <Modal title="Notifications" onClose={closeAll}>
          <EmptyState icon="bell" title="No notifications">
            New payment and service updates will appear here.
          </EmptyState>
        </Modal>
      ) : null}

      {moreOpen ? (
        <Modal title="More services" onClose={closeAll}>
          <div className="biller-list">
            {[...NAV_ITEMS.slice(3), ...HELP_ITEMS].map((item) => (
              <button
                key={item.to}
                className="biller"
                onClick={() => {
                  closeAll()
                  navigate(item.to)
                }}
              >
                <IconBox name={item.icon} />
                <strong>{item.label}</strong>
              </button>
            ))}
            <button
              className="biller"
              onClick={() => {
                closeAll()
                navigate('/app/account')
              }}
            >
              <IconBox name="user" />
              <strong>Account</strong>
            </button>
            <button
              className="biller"
              onClick={() => {
                closeAll()
                signOut()
                navigate('/')
              }}
            >
              <IconBox name="logout" tone="red" />
              <strong>Sign out</strong>
            </button>
            <button
              className="biller"
              onClick={() => {
                closeAll()
                navigate('/')
              }}
            >
              <IconBox name="home" />
              <strong>Public home</strong>
            </button>
          </div>
        </Modal>
      ) : null}
    </>
  )
}
