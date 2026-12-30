import { useMemo, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import {
  Button,
  EmptyState,
  Icon,
  IconBox,
  PageHead,
  Skeleton,
} from '../../design/components'
import { categoryMeta, GROUPS, type Group } from '../../lib/categories'
import { useDebounced } from '../../lib/motion'
import { useFetch } from '../../lib/useFetch'
import { fetchBillersFull, fetchCategories } from '../../api/billers'
import type { BillerDetail } from '../../api/types'

export default function BillsCatalogPage() {
  const navigate = useNavigate()
  const { category } = useParams()
  const categories = useFetch(fetchCategories, [])
  const billers = useFetch(fetchBillersFull, [])

  const [group, setGroup] = useState<Group>('All')
  const [query, setQuery] = useState('')
  const debounced = useDebounced(query, 280)

  const lockedCategory = category ? decodeURIComponent(category) : null
  const lockedMeta = lockedCategory ? categoryMeta(lockedCategory) : null

  const filteredCategories = useMemo(() => {
    const all = categories.data ?? []
    const q = debounced.trim().toLowerCase()
    return all.filter((c) => {
      if (lockedCategory && c.categoryName !== lockedCategory) return false
      if (q && !c.categoryName.toLowerCase().includes(q)) return false
      if (group !== 'All' && categoryMeta(c.categoryName).group !== group) return false
      return true
    })
  }, [categories.data, debounced, group, lockedCategory])

  const billersInCategory: BillerDetail[] = useMemo(() => {
    if (!lockedCategory) return []
    const list = billers.data ?? []
    return list.filter(
      (b) => (b.billerCategory ?? '').trim().toLowerCase() === lockedCategory.toLowerCase(),
    )
  }, [billers.data, lockedCategory])

  const loading = categories.loading || billers.loading
  const failed = categories.error ?? billers.error

  return (
    <div className="route-page">
      <PageHead
        title={lockedCategory ? lockedCategory : 'Pay a bill'}
        sub={
          lockedCategory
            ? 'Enter the details, then fetch the live bill from the provider.'
            : 'Choose a category, then find your biller.'
        }
        extra={
          lockedCategory ? (
            <Button kind="secondary" icon="back" onClick={() => navigate('/app/bills')}>
              All categories
            </Button>
          ) : undefined
        }
      />

      {lockedMeta ? (
        <div className="notice" style={{ marginBottom: 16 }}>
          <IconBox name={lockedMeta.icon} tone={lockedMeta.tone} />
          <span>
            Browsing <strong>{lockedCategory}</strong> billers
          </span>
        </div>
      ) : null}

      {!lockedCategory ? (
        <div className="searchfield" style={{ marginBottom: 14 }}>
          <Icon name="search" />
          <input
            placeholder="Search bill categories"
            aria-label="Search bill categories"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
          />
        </div>
      ) : null}

      {!lockedCategory ? (
        <div className="pills" role="tablist" aria-label="Service groups">
          {GROUPS.map((g) => (
            <button
              key={g}
              role="tab"
              aria-selected={group === g}
              className={`pill ${group === g ? 'active' : ''}`.trim()}
              onClick={() => setGroup(g)}
            >
              {g}
            </button>
          ))}
        </div>
      ) : null}

      {loading ? (
        <div className="services catalog">
          {Array.from({ length: 8 }).map((_, i) => (
            <div key={i} className="service">
              <Skeleton style={{ width: 40, height: 40, borderRadius: 12 }} />
              <Skeleton style={{ width: '70%', height: 12, marginTop: 12 }} />
            </div>
          ))}
        </div>
      ) : failed ? (
        <EmptyState icon="alert" title="We couldn't load bill services">
          {failed.message} — try again in a moment.
        </EmptyState>
      ) : !lockedCategory ? (
        filteredCategories.length === 0 ? (
          <EmptyState icon="search" title="No matching category">
            Try a different service name.
          </EmptyState>
        ) : (
          <div className="services catalog">
            {filteredCategories.map((c, i) => {
              const meta = categoryMeta(c.categoryName)
              return (
                <button
                  key={c.categoryName}
                  className="service"
                  style={{ ['--i' as string]: i }}
                  onClick={() => navigate(`/app/bills/${encodeURIComponent(c.categoryName)}`)}
                >
                  <IconBox name={meta.icon} tone={meta.tone} />
                  <strong>{c.categoryName}</strong>
                </button>
              )
            })}
          </div>
        )
      ) : (
        <>
          <h3 className="section-title" style={{ marginTop: 8 }}>
            Billers in {lockedCategory}
          </h3>
          {billers.error ? (
            <EmptyState icon="alert" title="Biller list unavailable">
              {billers.error.message}
            </EmptyState>
          ) : billersInCategory.length === 0 ? (
            <EmptyState icon="search" title="No biller configured yet">
              No biller for this category has been added to your BBPS service. A provider
              operations user can add one with its 14-character biller ID.
            </EmptyState>
          ) : (
            <div className="biller-list">
              {billersInCategory.map((b, i) => (
                <button
                  key={b.billerId}
                  className="biller"
                  style={{ ['--i' as string]: i }}
                  onClick={() =>
                    navigate(
                      `/app/bills/${encodeURIComponent(lockedCategory)}/${encodeURIComponent(b.billerId)}`,
                    )
                  }
                >
                  <IconBox name={lockedMeta?.icon ?? 'receipt'} tone={lockedMeta?.tone} />
                  <span>
                    <strong>{b.billerName}</strong>
                    <small>{b.billerId}</small>
                  </span>
                  <Icon name="chevron" />
                </button>
              ))}
            </div>
          )}
        </>
      )}
    </div>
  )
}
