// ─── Colors ──────────────────────────────────────────────────────────────────
export const colors = {
  primary:        '#4F46E5',  // Deep Indigo
  primaryLight:   '#818CF8',
  primaryDark:    '#3730A3',
  background:     '#F8FAFC',
  surface:        '#FFFFFF',
  surfaceVariant: '#F1F5F9',
  text:           '#1E293B',
  textSecondary:  '#64748B',
  textMuted:      '#94A3B8',
  border:         '#E2E8F0',
  success:        '#10B981',   // Paid / Approved
  successBg:      '#D1FAE5',
  warning:        '#F59E0B',   // Pending
  warningBg:      '#FEF3C7',
  error:          '#EF4444',   // Rejected / Delete
  errorBg:        '#FEE2E2',

  // ── Indigo Ledger "Financial Atelier" tokens ──────────────────────────────
  // Primary: deep indigo (#3525cd) for hero gradient start + accents
  indigo:          '#3525cd',
  indigoContainer: '#4f46e5',
  // Surface hierarchy
  surfaceLowest:         '#ffffff',
  surfaceContainerLow:   '#f2f4f6',
  surfaceContainerHigh:  '#e6e8ea',
  // Text
  onSurface:             '#191c1e',
  onSurfaceVariant:      '#464555',
  // Outlines / captions
  outline:               '#777587',
  outlineVariant:         '#c7c4d8',
  // Error (M3)
  ilError:              '#ba1a1a',
  ilErrorContainer:     '#ffdad6',
} as const

// ─── Spacing ──────────────────────────────────────────────────────────────────
export const spacing = {
  xs:  4,
  sm:  8,
  md:  12,
  lg:  16,
  xl:  20,
  xxl: 24,
  xxxl: 32,
} as const

// ─── Border Radius ────────────────────────────────────────────────────────────
export const radius = {
  sm:   6,
  md:   10,
  lg:   12,
  xl:   16,
  full: 9999,
} as const

// ─── Shadows ──────────────────────────────────────────────────────────────────
export const shadows = {
  sm: {
    shadowColor:  '#000',
    shadowOffset: { width: 0, height: 1 },
    shadowOpacity: 0.05,
    shadowRadius: 3,
    elevation: 2,
  },
  md: {
    shadowColor:  '#000',
    shadowOffset: { width: 0, height: 2 },
    shadowOpacity: 0.08,
    shadowRadius: 6,
    elevation: 4,
  },
  lg: {
    shadowColor:  '#000',
    shadowOffset: { width: 0, height: 4 },
    shadowOpacity: 0.10,
    shadowRadius: 12,
    elevation: 8,
  },
} as const

// ─── Expense Type → Icon Map ─────────────────────────────────────────────────
// Keys MUST match the UPPER_SNAKE_CASE enum values stored in Supabase.
// Update these keys if the ExpenseType enum values change.
export const expenseTypeIcons: Record<string, string> = {
  'TRAVEL':            'airplane',
  'EQUIPMENT':         'monitor',
  'MATERIALS':         'cube-outline',
  'SERVICES':          'briefcase-outline',
  'SOFTWARE_LICENSES': 'code-tags',
  'LABOUR_COSTS':      'account-hard-hat',
  'UTILITIES':        'lightning-bolt',
  'MISCELLANEOUS':     'dots-horizontal',
} as const

// ─── Status Colors ────────────────────────────────────────────────────────────
export const statusColors: Record<string, { text: string; bg: string }> = {
  paid:     { text: colors.success, bg: colors.successBg },
  pending:  { text: colors.warning, bg: colors.warningBg },
  overdue:  { text: colors.error,   bg: colors.errorBg  },
  approved: { text: colors.success, bg: colors.successBg },
  rejected: { text: colors.error,   bg: colors.errorBg  },
}

// ─── Project Status Colors ───────────────────────────────────────────────────
// Keys MUST match the UPPER_SNAKE_CASE enum values stored in Supabase.
// Current values from AdminApp ProjectStatus enum: ACTIVE, COMPLETED, ON_HOLD
export const projectStatusColors: Record<string, { text: string; bg: string }> = {
  ACTIVE:    { text: '#2e7d32', bg: '#dcfce7' },
  COMPLETED: { text: '#464555', bg: '#f2f4f6' },
  ON_HOLD:   { text: '#f57c00', bg: '#fef3c7' },
}
