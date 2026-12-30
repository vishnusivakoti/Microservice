import { Suspense, lazy, type ReactNode } from 'react'
import { Navigate, Route, Routes, useLocation } from 'react-router-dom'
import { AuthProvider, useAuth } from './auth/context'
import { ToastHost, Spinner } from './design/components'
import AppLayout from './features/shell/AppLayout'
import LandingPage from './features/landing/LandingPage'
import AuthPage from './features/auth/AuthPage'

const Dashboard = lazy(() => import('./features/dashboard/DashboardPage'))
const BillsCatalog = lazy(() => import('./features/bills/BillsCatalogPage'))
const BillFlow = lazy(() => import('./features/bills/BillFlowPage'))
const WalletPage = lazy(() => import('./features/wallet/WalletPage'))
const AepsPage = lazy(() => import('./features/aeps/AepsPage'))
const TransactionsPage = lazy(() => import('./features/transactions/TransactionsPage'))
const SupportPage = lazy(() => import('./features/support/SupportPage'))
const TicketsPage = lazy(() => import('./features/tickets/TicketsPage'))
const AccountPage = lazy(() => import('./features/account/AccountPage'))

function PageFallback() {
  return (
    <div style={{ padding: '40px 0' }}>
      <Spinner title="Loading" sub="One moment…" />
    </div>
  )
}

function Protected({ children }: { children: ReactNode }) {
  const { token } = useAuth()
  const location = useLocation()
  if (!token) {
    return <Navigate to="/login" replace state={{ returnTo: location.pathname }} />
  }
  return <>{children}</>
}

function Lazy({ children }: { children: ReactNode }) {
  return <Suspense fallback={<PageFallback />}>{children}</Suspense>
}

export default function App() {
  return (
    <AuthProvider>
      <ToastHost>
        <Routes>
          <Route path="/" element={<LandingPage />} />
          <Route path="/login" element={<AuthPage />} />
          <Route path="/register" element={<AuthPage mode="signup" />} />
          <Route
            path="/app"
            element={
              <Protected>
                <AppLayout />
              </Protected>
            }
          >
            <Route
              index
              element={
                <Lazy>
                  <Dashboard />
                </Lazy>
              }
            />
            <Route
              path="bills"
              element={
                <Lazy>
                  <BillsCatalog />
                </Lazy>
              }
            />
            <Route
              path="bills/:category"
              element={
                <Lazy>
                  <BillFlow />
                </Lazy>
              }
            />
            <Route
              path="bills/:category/:billerId"
              element={
                <Lazy>
                  <BillFlow />
                </Lazy>
              }
            />
            <Route
              path="wallet"
              element={
                <Lazy>
                  <WalletPage />
                </Lazy>
              }
            />
            <Route
              path="aeps"
              element={
                <Lazy>
                  <AepsPage />
                </Lazy>
              }
            />
            <Route
              path="transactions"
              element={
                <Lazy>
                  <TransactionsPage />
                </Lazy>
              }
            />
            <Route
              path="support"
              element={
                <Lazy>
                  <SupportPage />
                </Lazy>
              }
            />
            <Route
              path="tickets"
              element={
                <Lazy>
                  <TicketsPage />
                </Lazy>
              }
            />
            <Route
              path="account"
              element={
                <Lazy>
                  <AccountPage />
                </Lazy>
              }
            />
          </Route>
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </ToastHost>
    </AuthProvider>
  )
}
