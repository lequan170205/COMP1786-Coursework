export interface Expense {
  id:                 string
  project_id:         string
  date_of_expense:    number   // Unix timestamp ms
  amount:             number
  amount_usd:         number | null
  currency:           string
  expense_type:       string
  payment_method:     string
  claimant:           string
  payment_status:     string
  description:        string | null
  location:           string | null
  receipt_image_path: string | null
  latitude:           number | null
  longitude:          number | null
  created_at:         number
  updated_at:         number
  deleted_at:         number | null
  version:            number
}

// ─── Picker / Dropdown options ──────────────────────────────────────────────

export const CURRENCY_OPTIONS = [
  'USD', 'EUR', 'GBP', 'VND', 'JPY', 'AUD', 'CAD', 'SGD',
] as const

export const EXPENSE_TYPE_OPTIONS = [
  'TRAVEL',
  'EQUIPMENT',
  'MATERIALS',
  'SERVICES',
  'SOFTWARE_LICENSES',
  'LABOUR_COSTS',
  'UTILITIES',
  'MISCELLANEOUS',
] as const

export const PAYMENT_METHOD_OPTIONS = [
  'CASH',
  'CREDIT_CARD',
  'BANK_TRANSFER',
  'CHEQUE',
] as const

export const PAYMENT_STATUS_OPTIONS = [
  'PENDING',
  'APPROVED',
  'REJECTED',
  'PAID',
] as const

// ─── Sort ─────────────────────────────────────────────────────────────────────

export type PaymentStatusFilter = typeof PAYMENT_STATUS_OPTIONS[number]
export type SortField = 'date_of_expense' | 'amount'
export type SortOrder = 'asc' | 'desc'

export const SORT_OPTIONS = [
  { label: 'Newest',  field: 'date_of_expense' as SortField, order: 'desc' as SortOrder },
  { label: 'Oldest',  field: 'date_of_expense' as SortField, order: 'asc'  as SortOrder },
  { label: 'Highest', field: 'amount'           as SortField, order: 'desc' as SortOrder },
  { label: 'Lowest',  field: 'amount'           as SortField, order: 'asc'  as SortOrder },
] as const

// ─── Filter State ──────────────────────────────────────────────────────────────

export interface FilterCriteria {
  /** Exact match on payment_status. null = show all. */
  status:    PaymentStatusFilter | null
  /** Earliest date (inclusive). null = no lower bound. */
  startDate: number | null
  /** Latest date (inclusive). null = no upper bound. */
  endDate:   number | null
  /** Minimum USD amount. null = no lower bound. */
  minAmount: number | null
  /** Maximum USD amount. null = no upper bound. */
  maxAmount: number | null
  /** Sort field + direction. */
  sort:     { field: SortField; order: SortOrder }
}

export const DEFAULT_FILTER: FilterCriteria = {
  status:    null,
  startDate: null,
  endDate:   null,
  minAmount: null,
  maxAmount: null,
  sort:     { field: 'date_of_expense', order: 'desc' },
}

/** Returns true when any non-default filter is active. */
export function isFilterActive(f: FilterCriteria): boolean {
  return (
    f.status !== null ||
    f.startDate !== null ||
    f.endDate !== null ||
    f.minAmount !== null ||
    f.maxAmount !== null ||
    f.sort.field !== 'date_of_expense' ||
    f.sort.order !== 'desc'
  )
}

/** Count of active non-sort filters (used for badge display). */
export function activeFilterCount(f: FilterCriteria): number {
  let count = 0
  if (f.status !== null)    count++
  if (f.startDate !== null) count++
  if (f.endDate !== null)   count++
  if (f.minAmount !== null) count++
  if (f.maxAmount !== null) count++
  return count
}
