import type { Expense } from '../types/expense'

// ── Aggregation ──────────────────────────────────────────────────────────────

export function getTotalExpensesUsd(expenses: Expense[]): number {
  return expenses.reduce((sum, e) => sum + (e.amount_usd ?? e.amount ?? 0), 0)
}

// ── Budget ──────────────────────────────────────────────────────────────────

export function isBudgetExceeded(total: number, newAmount: number, budget: number): boolean {
  return total + newAmount > budget
}

export function getRemainingBudget(total: number, budget: number): number {
  return Math.max(0, budget - total)
}

// ── Formatting ────────────────────────────────────────────────────────────────

export function formatCurrencyUsd(amount: number): string {
  return new Intl.NumberFormat('en-US', {
    style: 'currency',
    currency: 'USD',
    minimumFractionDigits: 2,
  }).format(amount)
}
