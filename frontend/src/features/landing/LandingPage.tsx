import { useEffect } from 'react'
import { useNavigate } from 'react-router-dom'
import {
  Badge,
  BrandMark,
  BrandWord,
  Button,
  Connect,
  Icon,
  IconBox,
} from '../../design/components'
import { categoryMeta } from '../../lib/categories'
import { useFetch } from '../../lib/useFetch'
import { fetchCategories } from '../../api/billers'

/* Public acquisition site — v3 layout (handoff 8.1). The mini dashboard is
   an HTML/CSS product preview with clearly labeled illustrative figures, not
   an image and not protected data. */

function MarketingBrand({ onHome }: { onHome: () => void }) {
  return (
    <button className="brand marketing-brand" onClick={onHome} aria-label="Ind1ape home">
      <BrandMark />
      <span>
        <BrandWord />
      </span>
    </button>
  )
}

function PreviewPanel({ onNavigate }: { onNavigate: (to: string) => void }) {
  return (
    <div className="marketing-preview" aria-label="Illustrative retailer dashboard">
      <div className="preview-header">
        <div className="row">
          <div className="preview-mark">
            <Icon name="logo" />
          </div>
          <div>
            <strong>Ind1ape workspace</strong>
            <span>Retailer dashboard</span>
          </div>
        </div>
        <span className="preview-demo">Demo</span>
      </div>
      <div className="preview-wallet">
        <div className="row between">
          <span>
            <Icon name="wallet" /> Available BBPS wallet
          </span>
          <Icon name="lock" />
        </div>
        <strong>
          ₹24,850<span>.75</span>
        </strong>
        <div className="preview-wallet-foot">
          <span>Prefunded wallet</span>
          <button onClick={() => onNavigate('/app/wallet')}>
            <Icon name="plus" /> View wallet
          </button>
        </div>
      </div>
      <div className="preview-service-title">Quick services</div>
      <div className="preview-services">
        {(
          [
            ['Electricity', 'bolt', 'orange', '/app/bills/Electricity'],
            ['Recharge', 'phone', '', '/app/bills/Mobile%20Prepaid'],
            ['Cash withdrawal', 'fingerprint', 'green', '/app/aeps'],
            ['Transactions', 'swap', 'purple', '/app/transactions'],
          ] as const
        ).map(([label, icon, tone, to]) => (
          <button key={label} onClick={() => onNavigate(to)}>
            <IconBox name={icon} tone={tone} />
            <span>{label}</span>
          </button>
        ))}
      </div>
      <div className="preview-activity">
        <div className="row between">
          <strong>Recent activity</strong>
          <span className="sm">Sample transaction</span>
        </div>
        <div className="preview-activity-row">
          <IconBox name="bolt" tone="orange" />
          <span className="grow">
            <strong>Electricity bill</strong>
            <small>BBPS · Cash collected</small>
          </span>
          <span className="preview-activity-price">
            <strong>₹1,240.00</strong>
            <Badge status="Success" />
          </span>
        </div>
      </div>
    </div>
  )
}

export default function LandingPage() {
  const navigate = useNavigate()
  const categories = useFetch(fetchCategories, [])
  const go = (to: string) => navigate(to)
  const auth = (mode: 'signin' | 'signup') =>
    navigate(mode === 'signup' ? '/register' : '/login')

  const scroll = (id: string) => {
    const el = document.getElementById(id)
    if (!el) return
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    el.scrollIntoView({ behavior: reduced ? 'instant' : 'smooth', block: 'start' })
  }

  useEffect(() => {
    document.title = 'Ind1ape | Retailer Studio'
  }, [])

  const catalog = (categories.data ?? []).slice(0, 8)

  const serviceCards: {
    title: string
    icon: Parameters<typeof IconBox>[0]['name']
    tone: '' | 'green' | 'orange'
    tag: string
    desc: string
    features: string[]
    action: () => void
    cta: string
  }[] = [
    {
      title: 'BBPS bill payments',
      icon: 'receipt',
      tone: '',
      tag: 'Bharat Connect',
      desc: 'Help customers pay everyday household and financial bills.',
      features: ['Electricity, water & gas', 'Mobile, broadband & DTH', 'FASTag, insurance & loan repayment'],
      action: () => go('/app/bills'),
      cta: 'Explore bill payments',
    },
    {
      title: 'AEPS assisted banking',
      icon: 'fingerprint',
      tone: 'green',
      tag: 'Aadhaar-enabled',
      desc: 'Offer assisted banking with a compatible registered biometric device.',
      features: ['Cash withdrawal', 'Balance enquiry', 'Mini statement'],
      action: () => go('/app/aeps'),
      cta: 'Explore AEPS',
    },
    {
      title: 'Retailer wallet',
      icon: 'wallet',
      tone: 'orange',
      tag: 'Prefunded BBPS wallet',
      desc: 'Fund your wallet, pay bills and keep track of your transactions.',
      features: ['Wallet top-ups', 'Payment & wallet history', 'Receipt and support tools'],
      action: () => go('/app/wallet'),
      cta: 'Explore wallet',
    },
  ]

  const flowSteps: { title: string; icon: Parameters<typeof IconBox>[0]['name']; desc: string; status: string }[] = [
    {
      title: 'Top up wallet',
      icon: 'wallet',
      desc: 'Add funds to your BBPS retailer wallet through the supported funding method.',
      status: 'Wallet funded',
    },
    {
      title: 'Collect payment',
      icon: 'cash',
      desc: 'Collect the bill amount from your customer in cash or via your own UPI collection method.',
      status: 'Customer payment recorded',
    },
    {
      title: 'Pay the bill',
      icon: 'receipt',
      desc: 'Fetch and confirm the bill, pay from your wallet, then share the receipt after confirmation.',
      status: 'Provider confirmation',
    },
  ]

  const faq: [string, string][] = [
    [
      'Who is Ind1ape designed for?',
      'Ind1ape is designed for retailers and service counters that help customers with bill payments, recharges and assisted banking.',
    ],
    [
      'How does the retailer wallet work?',
      'For the BBPS flow, the retailer prefunds the wallet, collects payment from the customer and then pays the bill from the wallet. The wallet activity and bill reference can be reviewed in the retailer portal.',
    ],
    [
      'What is needed for AEPS?',
      'AEPS requires the appropriate service activation, customer consent and compatible registered biometric hardware. Bank and provider availability may vary.',
    ],
    [
      'What happens if a payment is pending?',
      'Check the transaction status and provider reference before retrying. Use complaint tracking if further follow-up is required.',
    ],
    [
      'Are the services on this website live?',
      'This is a design preview with sample figures. Payment, wallet funding, retailer registration and biometric operations connect to the retailer backend as configured for your deployment.',
    ],
  ]

  return (
    <div className="landing marketing-landing" id="landing-top">
      <header className="marketing-header">
        <div className="marketing-nav">
          <MarketingBrand onHome={() => scroll('landing-top')} />
          <nav className="marketing-links" aria-label="Landing page navigation">
            {(
              [
                ['Services', 'landing-services'],
                ['How it works', 'landing-flow'],
                ['For retailers', 'landing-retailers'],
                ['FAQ', 'landing-faq'],
              ] as const
            ).map(([label, id]) => (
              <button key={id} onClick={() => scroll(id)}>
                {label}
              </button>
            ))}
          </nav>
          <div className="marketing-nav-actions">
            <Button kind="secondary" icon="user" onClick={() => auth('signin')}>
              Sign in
            </Button>
            <Button kind="dark marketing-join" onClick={() => auth('signup')}>
              Become a retailer
            </Button>
          </div>
        </div>
      </header>

      <section className="marketing-hero">
        <div className="marketing-container marketing-hero-inner">
          <div className="marketing-copy">
            <div className="marketing-overline">
              <span className="marketing-small-mark">
                <Icon name="link" />
              </span>{' '}
              BBPS &amp; AEPS for retailers
            </div>
            <h1>
              Bring everyday finance <span>closer to home.</span>
            </h1>
            <p>
              Offer bill payments, recharges and assisted banking at your retail counter.
              Manage your wallet, customer transactions and service support in one
              organised workspace.
            </p>
            <div className="marketing-actions">
              <Button kind="dark" onClick={() => auth('signup')}>
                Become a retailer
              </Button>
              <Button kind="secondary" onClick={() => go('/app')}>
                Explore the demo
              </Button>
            </div>
            <div className="marketing-trust">
              <span>
                <Icon name="receipt" /> BBPS / Bharat Connect
              </span>
              <span>
                <Icon name="fingerprint" /> AEPS-ready workflow
              </span>
            </div>
          </div>
          <div className="marketing-preview-wrap">
            <PreviewPanel onNavigate={go} />
          </div>
        </div>
      </section>

      <section className="marketing-container marketing-section" id="landing-services">
        <div className="marketing-section-heading">
          <div>
            <h2>Services for your retail counter.</h2>
            <p>
              Give customers access to the everyday financial services they need, from a
              single platform.
            </p>
          </div>
        </div>
        <div className="marketing-service-grid">
          {serviceCards.map((card) => (
            <article key={card.title} className="marketing-service-card">
              <div className="marketing-service-top">
                <IconBox name={card.icon} tone={card.tone} />
                <span>{card.tag}</span>
              </div>
              <h3>{card.title}</h3>
              <p>{card.desc}</p>
              <ul>
                {card.features.map((f) => (
                  <li key={f}>
                    <Icon name="checkcircle" />
                    <span>{f}</span>
                  </li>
                ))}
              </ul>
              <Button kind="secondary full" onClick={card.action}>
                {card.cta}
              </Button>
            </article>
          ))}
        </div>
        <div className="marketing-catalog">
          <div className="marketing-catalog-head">
            <h3>Bill payments &amp; recharge categories</h3>
            <button className="link" onClick={() => go('/app/bills')}>
              Browse all services
            </button>
          </div>
          <div className="marketing-catalog-grid">
            {catalog.map((c, i) => {
              const meta = categoryMeta(c.categoryName)
              return (
                <button
                  key={c.categoryName}
                  className="service"
                  style={{ ['--i' as string]: i }}
                  onClick={() => go(`/app/bills/${encodeURIComponent(c.categoryName)}`)}
                >
                  <IconBox name={meta.icon} tone={meta.tone} />
                  <strong>{c.categoryName}</strong>
                </button>
              )
            })}
          </div>
        </div>
      </section>

      <section id="landing-flow" className="marketing-flow">
        <div className="marketing-container">
          <div className="marketing-section-heading">
            <div>
              <h2>From customer collection to bill payment.</h2>
              <p>
                The BBPS flow is straightforward: collect the customer’s money and use
                your prefunded retailer wallet to complete the bill.
              </p>
            </div>
            <Connect />
          </div>
          <div className="marketing-flow-grid">
            {flowSteps.map((step, i) => (
              <article key={step.title} className="flow-step">
                <div className="flow-step-top">
                  <span className="flow-number">{i + 1}</span>
                  <IconBox name={step.icon} tone={i === 0 ? '' : i === 1 ? 'orange' : 'green'} />
                </div>
                <h3>{step.title}</h3>
                <p>{step.desc}</p>
                <div className="flow-status">
                  <Icon name="checkcircle" />
                  <span>{step.status}</span>
                </div>
              </article>
            ))}
          </div>
          <div className="marketing-flow-note">
            <Icon name="info" />
            <span>
              AEPS is a separate assisted-banking service. Settlement, device
              availability and applicable fees depend on the configured provider.
            </span>
          </div>
        </div>
      </section>

      <section
        className="marketing-container marketing-section marketing-ops"
        id="landing-retailers"
      >
        <div className="ops-copy">
          <h2>More control over every transaction.</h2>
          <p>
            Keep track of customer payments, wallet movements and service issues from a
            single retailer workspace.
          </p>
          <div className="ops-features">
            {(
              [
                ['chart', 'Transaction insights', 'See the volume of successful, pending and failed payments at a glance.'],
                ['receipt', 'Digital receipts', 'Find past transactions by reference and review or download receipts.'],
                ['headset', 'Support & complaint tracking', 'Register a complaint with the transaction details and track its progress.'],
              ] as const
            ).map(([icon, title, desc]) => (
              <div key={title}>
                <IconBox name={icon} />
                <div>
                  <h3>{title}</h3>
                  <p>{desc}</p>
                </div>
              </div>
            ))}
          </div>
          <Button kind="dark" icon="home" onClick={() => go('/app')}>
            Preview retailer dashboard
          </Button>
        </div>
        <div className="ops-dashboard">
          <div className="ops-dashboard-header">
            <div>
              <strong>Transaction overview</strong>
              <small>Illustrative retailer activity</small>
            </div>
            <IconBox name="chart" />
          </div>
          <div className="ops-metrics">
            {(
              [
                ['Total', '43', 'blue'],
                ['Success', '38', 'green'],
                ['Pending', '2', 'orange'],
                ['Failed', '3', 'red'],
              ] as const
            ).map(([label, value, cls]) => (
              <div key={label} className={`ops-metric ${cls}`}>
                <span>{label}</span>
                <strong>{value}</strong>
                <div />
              </div>
            ))}
          </div>
          <div className="ops-completion">
            <div className="ops-ring">
              <strong>
                88<span>%</span>
              </strong>
            </div>
            <div>
              <strong>Completion rate</strong>
              <p>38 of 43 sample transactions confirmed</p>
              <div className="ops-status">
                <span>
                  <i /> Success
                </span>
                <span>
                  <i /> Pending
                </span>
                <span>
                  <i /> Failed
                </span>
              </div>
            </div>
          </div>
          <div className="ops-log">
            <h3>Recent transactions</h3>
            {(
              [
                ['Electricity bill', 'bolt', '₹1,240.00', 'Success'],
                ['Cash withdrawal', 'fingerprint', '₹2,500.00', 'Success'],
                ['FASTag recharge', 'car', '₹500.00', 'Pending'],
              ] as const
            ).map(([label, icon, amount, status]) => (
              <div key={label} className="ops-log-row">
                <IconBox name={icon} />
                <strong>{label}</strong>
                <span>{amount}</span>
                <Badge status={status} />
              </div>
            ))}
          </div>
        </div>
      </section>

      <section className="marketing-faq marketing-container marketing-section" id="landing-faq">
        <div className="faq-heading">
          <h2>Questions before getting started?</h2>
          <p>Find answers about the retailer workflow.</p>
          <Button kind="secondary" icon="headset" onClick={() => go('/app/support')}>
            Explore retailer support
          </Button>
        </div>
        <div className="faq-list">
          {faq.map(([q, a]) => (
            <details key={q}>
              <summary>
                {q}
                <span className="faq-plus">
                  <Icon name="plus" />
                </span>
              </summary>
              <p>{a}</p>
            </details>
          ))}
        </div>
      </section>

      <section className="marketing-cta">
        <div className="marketing-container cta-inner">
          <div>
            <h2>Ready to explore Ind1ape?</h2>
            <p>See how the retailer portal could fit your day-to-day operations.</p>
          </div>
          <div className="marketing-actions">
            <Button kind="cyan" onClick={() => auth('signup')}>
              Become a retailer
            </Button>
            <Button kind="ghost" icon="user" onClick={() => auth('signin')}>
              Sign in
            </Button>
          </div>
        </div>
      </section>

      <footer className="marketing-footer">
        <div className="marketing-container">
          <div className="footer-main">
            <div>
              <MarketingBrand onHome={() => scroll('landing-top')} />
              <p>
                Bill payments, assisted banking and wallet management for retail
                counters.
              </p>
            </div>
            <div>
              <h3>Services</h3>
              <button onClick={() => go('/app/bills')}>Bill payments</button>
              <button onClick={() => go('/app/aeps')}>AEPS</button>
              <button onClick={() => go('/app/wallet')}>Wallet</button>
            </div>
            <div>
              <h3>Retailers</h3>
              <button onClick={() => auth('signup')}>Become a retailer</button>
              <button onClick={() => go('/app')}>Demo dashboard</button>
              <button onClick={() => scroll('landing-faq')}>FAQs</button>
            </div>
          </div>
          <div className="footer-bottom">
            <span>© Ind1ape</span>
            <span>Bill payments, assisted banking and wallet management.</span>
          </div>
        </div>
      </footer>
    </div>
  )
}
