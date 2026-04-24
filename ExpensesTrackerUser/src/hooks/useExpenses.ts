import { useState, useEffect, useCallback, useRef } from 'react'
import { supabase } from '../lib/supabase'
import type { Expense } from '../types/expense'

// ── FX API ──────────────────────────────────────────────────────────────────

/** Fetches the latest USD-per-unit rates for all supported currencies.
 *  Returns a Record<currencyCodeLower, rateToUsd> or null on failure. */
async function fetchFxRates(): Promise<Record<string, number> | null> {
  try {
    const res = await fetch(
      'https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@latest/v1/currencies/usd.json'
    )
    if (!res.ok) throw new Error(`HTTP ${res.status}`)
    const data = await res.json()
    const rates = data?.usd as Record<string, number> | undefined
    if (!rates) throw new Error('Rates payload missing')
    return rates
  } catch (e) {
    console.warn('[useExpenses] FX rate fetch failed:', e)
    return null
  }
}

/** Converts an amount in `currency` to USD using the provided rates map.
 *  Rates from fawazahmed0 are "1 X = rate USD", so divide amount by rate.
 *  Returns the original amount if the rate is unavailable. */
function toUsd(amount: number, currency: string, rates: Record<string, number>): number {
  const upper = currency.toUpperCase()
  const rate  = rates[upper] ?? rates[currency.toLowerCase()] ?? 0
  if (rate === 0) return amount
  return amount / rate
}

// ── Hook ────────────────────────────────────────────────────────────────────

/**
 * Fetches all non-deleted expenses for a given project, then immediately
 * recalculates amount_usd for every row using the latest live FX rates.
 *
 * FX recalculation is applied IN-MEMORY ONLY — no writes to the database.
 * This keeps the operation strictly read-only, preventing interference with
 * Optimistic Concurrency Control (OCC) locks used by the Admin App.
 * If the FX API is unreachable the raw database values are returned unchanged.
 */
export function useExpenses(projectId: string) {
  const [expenses, setExpenses] = useState<Expense[]>([])
  const [loading, setLoading]   = useState(true)
  /** True when a background refetch is in progress — keeps stale data on-screen */
  const [isFetching, setIsFetching] = useState(false)
  /** Snapshot ref — always holds the last known non-zero expenses count.
   *  Used to distinguish "initial empty load" from "background refetch" without
   *  forcing expenses.length into the useCallback dependency array. */
  const fetchRef = useRef(0)
  const [error, setError]       = useState<string | null>(null)

  const fetch = useCallback(async () => {
    if (!projectId) return

    // Snapshot the current count BEFORE the async call so the value is stable
    // for the entire duration of this fetch invocation.
    const prevCount = fetchRef.current
    const hasStaleData = prevCount > 0

    // Stale-while-revalidate: if we already have data, don't wipe it while fetching.
    if (hasStaleData) {
      setIsFetching(true)
    } else {
      setLoading(true)
    }
    setError(null)

    // 1. Fetch raw expenses from Supabase
    const { data, error: sbError } = await supabase
      .from('expenses')
      .select('*')
      .eq('project_id', projectId)
      .eq('is_deleted', false)
      .order('date_of_expense', { ascending: false })

    if (sbError) {
      setError(sbError.message)
      // On error, only clear the list if this was the initial load (no stale data).
      if (prevCount === 0) setExpenses([])
      fetchRef.current = prevCount
      setLoading(false)
      setIsFetching(false)
      return
    }

    const raw = (data as Expense[]) ?? []

    // 2. Fetch latest FX rates (best-effort — failure is non-fatal)
    const rates = await fetchFxRates()

    let final: Expense[]
    if (rates) {
      // Patch in-memory only — the UI, dashboard, and budget checks all read from
      // this array. amount_usd is never written back to the database here so
      // silentPatch cannot interfere with OCC locks or the Admin App.
      final = raw.map((expense) => ({
        ...expense,
        amount_usd: toUsd(expense.amount, expense.currency, rates),
      }))
    } else {
      // FX API unavailable — fall back to stored values
      final = raw
    }

    setExpenses(final)
    fetchRef.current = final.length
    setLoading(false)
    setIsFetching(false)
  }, [projectId])

  useEffect(() => { fetch() }, [fetch])

  return { expenses, loading, isFetching, error, refetch: fetch }
}

// ── Single-row soft-delete ─────────────────────────────────────────────────

/**
 * Performs a soft-delete on a single expense by setting is_deleted = true.
 */
export async function deleteExpense(expenseId: string) {
  const now = Date.now()
  const { error } = await supabase
    .from('expenses')
    .update({
      is_deleted: true,
      deleted_at: now,
      updated_at: now,
    })
    .eq('id', expenseId)
  if (error) throw new Error(error.message)
}

// ── Batch soft-delete ───────────────────────────────────────────────────────

/**
 * Performs a soft-delete on multiple expenses in a single batch operation.
 * Uses Supabase .update({ is_deleted: true }) — never .delete().
 */
export async function deleteMultipleExpenses(ids: string[]) {
  if (ids.length === 0) return
  const now = Date.now()
  const { error } = await supabase
    .from('expenses')
    .update({
      is_deleted: true,
      deleted_at: now,
      updated_at: now,
    })
    .in('id', ids)
  if (error) throw new Error(error.message)
}
