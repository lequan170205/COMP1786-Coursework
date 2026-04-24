import { useState, useEffect, useCallback, useRef } from 'react'
import { supabase } from '../lib/supabase'
import type { Project } from '../types/project'

export type EnrichedProject = Project & {
  isFavourite: boolean
  /** Total USD amount of all non-deleted expenses on this project. */
  total_spent_usd: number
}

/**
 * Fetches live FX rates from the fawazahmed0 CDN API.
 * Returns a Record<currencyCode, rateToUsd> or null on failure.
 */
async function fetchFxRates(): Promise<Record<string, number> | null> {
  try {
    const res = await fetch(
      'https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@latest/v1/currencies/usd.json'
    )
    if (!res.ok) return null
    const data = await res.json()
    const rates = data?.usd as Record<string, number> | undefined
    return rates ?? null
  } catch {
    return null
  }
}

/**
 * Converts `amount` in `currency` to USD using the provided rates map.
 * Rates from fawazahmed0 are "1 foreign = rate USD", so divide.
 */
function toUsd(amount: number, currency: string, rates: Record<string, number>): number {
  const r = rates[currency.toLowerCase()] ?? rates[currency.toUpperCase()] ?? 0
  return r > 0 ? amount / r : amount
}

/**
 * Fetches projects from Supabase with optional search and date filtering.
 * Aggregates `total_spent_usd` by fetching live FX rates and converting every expense
 * amount to USD — matching the behaviour of `getTotalExpensesUsd` used on the detail screen.
 */
export function useProjects(
  searchQuery: string,
  dateFilter: number | null,
  favouriteIds: Set<string>
) {
  const [projects, setProjects] = useState<EnrichedProject[]>([])
  const [loading, setLoading]   = useState(true)
  const [isFetching, setIsFetching] = useState(false)
  const fetchRef = useRef(0)
  const [error, setError] = useState<string | null>(null)

  const fetch = useCallback(async () => {
    const prevCount = fetchRef.current
    const hasStaleData = prevCount > 0

    if (hasStaleData) {
      setIsFetching(true)
    } else {
      setLoading(true)
    }
    setError(null)
    fetchRef.current = prevCount

    // ── Step 1: Fetch live FX rates ───────────────────────────────────────
    const rates = await fetchFxRates()

    // ── Step 2: Fetch projects with LEFT JOIN on expenses ─────────────────
    let query = supabase
      .from('projects')
      .select(`
        *,
        expenses (
          id,
          amount,
          currency,
          amount_usd,
          is_deleted
        )
      `)
      .eq('is_deleted', false)
      .order('start_date', { ascending: false })

    if (searchQuery.trim()) {
      const q = `%${searchQuery.trim()}%`
      query = query.or(`project_code.ilike.${q},project_name.ilike.${q}`)
    }

    if (dateFilter) {
      query = query
        .lte('start_date', dateFilter)
        .or(`end_date.gte.${dateFilter},end_date.is.null`)
    }

    const { data, error: sbError } = await query

    if (sbError) {
      setError(sbError.message)
      if (prevCount === 0) setProjects([])
      fetchRef.current = prevCount
      setLoading(false)
      setIsFetching(false)
      return
    } else {
      // ── Step 3: Map relational rows → EnrichedProject ─────────────────
      const enriched: EnrichedProject[] = ((data as Project[] | null) ?? []).map(
        (row: Project & { expenses?: Array<{ amount: number; currency: string; amount_usd: number | null; is_deleted: boolean }> }) => {
          const valid = row.expenses?.filter((e) => e.is_deleted === false) ?? []
          // Convert each expense to USD using live rates. If rates failed, fall back
          // to amount_usd ?? amount (original behaviour).
          const total_spent_usd = valid.reduce((sum, e) => {
            if (rates) {
              return sum + toUsd(e.amount, e.currency, rates)
            }
            return sum + (e.amount_usd ?? e.amount ?? 0)
          }, 0)
          return {
            ...row,
            isFavourite: favouriteIds.has(row.id),
            total_spent_usd,
          }
        }
      )
      setProjects(enriched)
      fetchRef.current = enriched.length
    }

    setLoading(false)
    setIsFetching(false)
  }, [searchQuery, dateFilter, favouriteIds])

  useEffect(() => { fetch() }, [fetch])

  return { projects, loading, isFetching, error, refetch: fetch }
}
