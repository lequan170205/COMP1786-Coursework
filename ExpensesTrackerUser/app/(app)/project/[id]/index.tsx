import { useState, useCallback, useMemo } from 'react'
import { SafeAreaView, useSafeAreaInsets } from 'react-native-safe-area-context'
import {
  View,
  FlatList,
  StyleSheet,
  RefreshControl,
  Pressable,
  Alert,
  LayoutAnimation,
  Platform,
  UIManager,
  TextInput,
  ScrollView,
} from 'react-native'
import {
  Text,
  Button,
  ActivityIndicator,
  Surface,
  FAB,
} from 'react-native-paper'
import { LinearGradient } from 'expo-linear-gradient'
import { Stack, useLocalSearchParams, useRouter, useFocusEffect } from 'expo-router'
import MaterialCommunityIcons from '@expo/vector-icons/MaterialCommunityIcons'
import { useExpenses, deleteMultipleExpenses } from '../../../../src/hooks/useExpenses'
import { useProjectBudget } from '../../../../src/hooks/useProjectBudget'
import { CustomScreenHeader } from '../../../../src/components/CustomScreenHeader'
import { Card, EmptyState, IconCircle, StatusPill } from '../../../../src/components/ui'
import { BudgetProgressBar } from '../../../../src/components/BudgetProgressBar'
import { ExpenseFilterModal } from '../../../../src/components/ExpenseFilterModal'
import { useAuth } from '../../../../src/context/AuthContext'
import { expenseTypeIcons, statusColors, colors } from '../../../../src/theme'
import {
  lightImpact,
  mediumImpact,
  notificationSuccess,
  notificationError,
  notificationWarning,
} from '../../../../src/utils/haptics'
import { getTotalExpensesUsd } from '../../../../src/utils/financeUtils'
import {
  EXPENSE_TYPE_OPTIONS,
  DEFAULT_FILTER,
  isFilterActive,
  activeFilterCount,
  type FilterCriteria,
} from '../../../../src/types/expense'

// Enable LayoutAnimation on Android (required)
if (Platform.OS === 'android' && UIManager.setLayoutAnimationEnabledExperimental) {
  UIManager.setLayoutAnimationEnabledExperimental(true)
}

function formatTimestamp(ts: number): string {
  try {
    return new Date(ts).toLocaleDateString('en-US', {
      month: 'short',
      day: 'numeric',
      year: 'numeric',
    })
  } catch {
    return String(ts)
  }
}

const EXPENSE_TYPE_LABELS: Record<string, string> = {
  TRAVEL: 'Travel',
  EQUIPMENT: 'Equipment',
  MATERIALS: 'Materials',
  SERVICES: 'Services',
  SOFTWARE_LICENSES: 'Software',
  LABOUR_COSTS: 'Labour',
  UTILITIES: 'Utilities',
  MISCELLANEOUS: 'Misc',
}

// ── Financial Dashboard Header ──────────────────────────────────────────────
function FinancialDashboard({ expenses, budget }: { expenses: any[]; budget: number }) {
  const total   = getTotalExpensesUsd(expenses)
  const paid    = getTotalExpensesUsd(expenses.filter(e => e.payment_status?.toLowerCase() === 'paid'))
  const pending = getTotalExpensesUsd(expenses.filter(e => e.payment_status?.toLowerCase() === 'pending'))
  const count = expenses.length
  const remaining = budget > 0 ? Math.max(budget - total, 0) : 0

  return (
    <Surface style={dashboardStyles.shell} elevation={0}>
      <LinearGradient
        colors={[colors.indigo, colors.indigoContainer]}
        start={{ x: 0, y: 0 }}
        end={{ x: 1, y: 1 }}
        style={dashboardStyles.container}
      >
        <Text style={dashboardStyles.label}>Financial Overview</Text>
        <View className="flex-row items-start justify-between">
          <View style={{ flex: 1, marginRight: 12 }}>
            <Text style={dashboardStyles.total}>
              ${total.toLocaleString('en-US', { minimumFractionDigits: 2 })}
            </Text>
            <Text style={dashboardStyles.subtitle}>Total Expenses</Text>
          </View>

          <View style={dashboardStyles.countBadge}>
            <Text style={dashboardStyles.countValue}>{count}</Text>
            <Text style={dashboardStyles.countLabel}>records</Text>
          </View>
        </View>

        <View style={dashboardStyles.metricRow}>
          <View style={dashboardStyles.metricCard}>
            <Text style={dashboardStyles.metricLabel}>Paid</Text>
            <Text style={dashboardStyles.metricValue}>
              ${paid.toLocaleString('en-US', { minimumFractionDigits: 2 })}
            </Text>
          </View>

          <View style={dashboardStyles.metricCard}>
            <Text style={dashboardStyles.metricLabel}>Pending</Text>
            <Text style={dashboardStyles.metricValue}>
              ${pending.toLocaleString('en-US', { minimumFractionDigits: 2 })}
            </Text>
          </View>

          <View style={dashboardStyles.metricCard}>
            <Text style={dashboardStyles.metricLabel}>{budget > 0 ? 'Remaining' : 'Budget'}</Text>
            <Text style={dashboardStyles.metricValue}>
              ${(budget > 0 ? remaining : budget).toLocaleString('en-US', { minimumFractionDigits: 2 })}
            </Text>
          </View>
        </View>

        {budget > 0 && (
          <View style={dashboardStyles.budgetBarWrapper}>
            <BudgetProgressBar budget={budget} spent={total} />
          </View>
        )}
      </LinearGradient>
    </Surface>
  )
}

const dashboardStyles = StyleSheet.create({
  shell: {
    margin: 16,
    marginBottom: 8,
    borderRadius: 24,
    overflow: 'hidden',
  },
  container: {
    padding: 20,
  },
  label: {
    fontSize: 12,
    fontWeight: '600',
    color: 'rgba(255,255,255,0.6)',
    textTransform: 'uppercase',
    letterSpacing: 1,
    marginBottom: 6,
  },
  total: {
    fontSize: 40,
    fontWeight: '700',
    color: '#FFFFFF',
    letterSpacing: -1,
    marginBottom: 4,
  },
  subtitle: {
    fontSize: 13,
    color: 'rgba(255,255,255,0.55)',
  },
  countBadge: {
    minWidth: 74,
    paddingHorizontal: 12,
    paddingVertical: 10,
    borderRadius: 16,
    backgroundColor: 'rgba(255,255,255,0.14)',
    borderWidth: 1,
    borderColor: 'rgba(255,255,255,0.16)',
    alignItems: 'center',
  },
  countValue: {
    fontSize: 22,
    fontWeight: '700',
    color: '#FFFFFF',
  },
  countLabel: {
    fontSize: 11,
    fontWeight: '700',
    textTransform: 'uppercase',
    color: 'rgba(255,255,255,0.62)',
  },
  metricRow: {
    flexDirection: 'row',
    gap: 10,
    marginTop: 18,
  },
  metricCard: {
    flex: 1,
    paddingHorizontal: 12,
    paddingVertical: 12,
    borderRadius: 16,
    backgroundColor: 'rgba(255,255,255,0.12)',
    borderWidth: 1,
    borderColor: 'rgba(255,255,255,0.14)',
  },
  metricLabel: {
    fontSize: 11,
    fontWeight: '700',
    color: 'rgba(255,255,255,0.62)',
    textTransform: 'uppercase',
    letterSpacing: 0.4,
  },
  metricValue: {
    fontSize: 14,
    fontWeight: '700',
    color: '#FFFFFF',
    marginTop: 4,
  },
  budgetBarWrapper: {
    marginTop: 18,
    paddingTop: 16,
    borderTopWidth: 1,
    borderTopColor: 'rgba(255,255,255,0.15)',
  },
})

// ── Search & Filter Bar ──────────────────────────────────────────────────
const filterStyles = StyleSheet.create({
  wrapper: {
    paddingHorizontal: 16,
    paddingBottom: 12,
    gap: 10,
  },
  searchRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
  },
  searchContainer: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    backgroundColor: colors.surface,
    borderRadius: 12,
    borderWidth: 1,
    borderColor: colors.border,
    paddingHorizontal: 12,
    height: 42,
    gap: 8,
  },
  searchInput: {
    flex: 1,
    fontSize: 15,
    color: colors.text,
    paddingVertical: 0,
    height: '100%',
  },
  filterBtn: {
    width: 42,
    height: 42,
    borderRadius: 12,
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.border,
    alignItems: 'center',
    justifyContent: 'center',
  },
  filterBtnActive: {
    backgroundColor: colors.primary,
    borderColor: colors.primary,
  },
  badge: {
    position: 'absolute',
    top: -4,
    right: -4,
    minWidth: 18,
    height: 18,
    borderRadius: 9,
    backgroundColor: '#EF4444',
    alignItems: 'center',
    justifyContent: 'center',
    paddingHorizontal: 4,
  },
  badgeText: {
    fontSize: 10,
    fontWeight: '700',
    color: '#FFFFFF',
  },
  chipScroll: {},
  chipRow: {
    flexDirection: 'row',
    gap: 8,
    paddingRight: 4,
  },
  chip: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: 12,
    paddingVertical: 6,
    borderRadius: 9999,
    gap: 4,
    borderWidth: 1,
  },
  chipActive: {
    backgroundColor: colors.primary,
    borderColor: colors.primary,
  },
  chipInactive: {
    backgroundColor: colors.surfaceVariant,
    borderColor: colors.border,
  },
  chipText: {
    fontSize: 13,
    fontWeight: '500',
  },
  chipTextActive: { color: '#fff' },
  chipTextInactive: { color: colors.textSecondary },
})

// ── Expense Item Card ──────────────────────────────────────────────────────
interface ExpenseCardProps {
  item: any
  selected: boolean
  selectionMode: boolean
  onPress: () => void
  onLongPress: () => void
}

function ExpenseCard({ item, selected, selectionMode, onPress, onLongPress }: ExpenseCardProps) {
  const iconName = expenseTypeIcons[item.expense_type] ?? 'cash'
  const statusColor =
    statusColors[item.payment_status?.toLowerCase()] ??
    { text: colors.textSecondary, bg: colors.surfaceVariant }

  const dimmed = selectionMode && !selected

  const cardBackground = dimmed
    ? colors.background
    : selected
      ? colors.surfaceVariant
      : colors.surface
  const claimant = item.claimant?.trim() || 'Unknown claimant'
  const location = item.location?.trim()
  const expenseTypeLabel =
    EXPENSE_TYPE_LABELS[item.expense_type] ??
    String(item.expense_type ?? 'Expense')
      .toLowerCase()
      .replace(/_/g, ' ')
      .replace(/\b\w/g, (char) => char.toUpperCase())

  return (
    <Pressable onPress={onPress} onLongPress={onLongPress} delayLongPress={400}>
      <Card
        style={{
          backgroundColor: cardBackground,
          borderWidth: 1,
          borderColor: selected ? colors.primary : colors.outlineVariant,
          opacity: dimmed ? 0.84 : 1,
        }}
      >
        <View style={{ gap: 12 }}>
          <View style={itemStyles.headerRow}>
            <View style={itemStyles.headerLeft}>
              <IconCircle
                icon={iconName}
                size={46}
                color={selected ? colors.primary : dimmed ? colors.textMuted : colors.primary}
              />
              <View style={itemStyles.headerTextBlock}>
                <Text style={[itemStyles.type, dimmed && itemStyles.dimmed]} numberOfLines={1}>
                  {expenseTypeLabel}
                </Text>
                <View style={itemStyles.inlineMetaRow}>
                  <MaterialCommunityIcons
                    name="account-outline"
                    size={12}
                    color={dimmed ? colors.textMuted : colors.outline}
                  />
                  <Text style={[itemStyles.claimant, dimmed && itemStyles.dimmed]} numberOfLines={1}>
                    {claimant}
                  </Text>
                </View>
                {item.description && (
                  <Text style={[itemStyles.description, dimmed && itemStyles.dimmed]} numberOfLines={1}>
                    {item.description}
                  </Text>
                )}
              </View>
            </View>

            <View style={itemStyles.headerRight}>
              <Text
                style={[itemStyles.amount, dimmed && itemStyles.dimmedAmount]}
                numberOfLines={1}
              >
                {item.currency}{' '}
                {item.amount.toLocaleString('en-EU', { minimumFractionDigits: 2 })}
              </Text>
              <StatusPill
                label={item.payment_status}
                textColor={statusColor.text}
                bgColor={statusColor.bg}
              />
            </View>
          </View>

            <View
              className="rounded-2xl px-3 py-2.5"
              style={{ backgroundColor: dimmed ? colors.background : colors.surfaceContainerLow }}
            >
            <View style={itemStyles.inlineMetaRow}>
              <MaterialCommunityIcons
                name="calendar-range-outline"
                size={12}
                color={dimmed ? colors.textMuted : colors.outline}
              />
              <Text style={[itemStyles.meta, dimmed && itemStyles.dimmed]} numberOfLines={1}>
                {formatTimestamp(item.date_of_expense)}
              </Text>
            </View>

              {location ? (
                <View style={[itemStyles.inlineMetaRow, itemStyles.locationRow]}>
                  <MaterialCommunityIcons
                    name="map-marker-outline"
                    size={12}
                    color={dimmed ? colors.textMuted : colors.outline}
                  />
                  <Text
                    style={[itemStyles.meta, itemStyles.locationText, dimmed && itemStyles.dimmed]}
                    numberOfLines={1}
                    ellipsizeMode="tail"
                  >
                    {location}
                  </Text>
                </View>
              ) : null}
          </View>

          {selectionMode && (
            <View style={styles.checkOverlay} pointerEvents="none">
              <View
                style={[
                  styles.checkCircle,
                  selected ? styles.checkCircleSelected : styles.checkCircleUnselected,
                ]}
              >
                {selected && (
                  <MaterialCommunityIcons name="check" size={12} color="#fff" />
                )}
              </View>
            </View>
          )}
        </View>
      </Card>
    </Pressable>
  )
}

const itemStyles = StyleSheet.create({
  headerRow: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    justifyContent: 'space-between',
  },
  headerLeft: {
    flexDirection: 'row',
    alignItems: 'center',
    flex: 1,
    minWidth: 0,
    marginRight: 10,
  },
  headerTextBlock: {
    flex: 1,
    minWidth: 0,
    marginLeft: 12,
  },
  headerRight: {
    alignItems: 'flex-end',
    marginLeft: 8,
    maxWidth: '42%',
  },
  inlineMetaRow: {
    flexDirection: 'row',
    alignItems: 'center',
    minWidth: 0,
    gap: 6,
  },
  type: { fontSize: 15, fontWeight: '700', color: colors.text, marginBottom: 4 },
  claimant: { fontSize: 12, color: colors.outline, fontWeight: '500', flexShrink: 1 },
  description: { fontSize: 12, color: colors.textSecondary, fontStyle: 'italic', marginTop: 4 },
  meta: { fontSize: 12, color: colors.outline, fontWeight: '500' },
  metaSeparator: { fontSize: 11, color: colors.outlineVariant },
  locationRow: {
    marginTop: 8,
  },
  locationText: {
    flex: 1,
    minWidth: 0,
  },
  amount: { fontSize: 16, fontWeight: '700', color: colors.text, textAlign: 'right' },
  dimmed: { color: colors.textMuted },
  dimmedAmount: { color: colors.textMuted, fontWeight: '600' },
})

// ── Floating Contextual Action Bar ────────────────────────────────────────
interface SelectionActionBarProps {
  count: number
  onCancel: () => void
  onDelete: () => void
  deleting: boolean
}

function SelectionActionBar({ count, onCancel, onDelete, deleting }: SelectionActionBarProps) {
  const canDelete = count > 0 && !deleting

  return (
    <Surface style={actionBarStyles.pill}>
      <View className="flex-row items-center justify-between px-5 py-3.5">
        <Pressable onPress={onCancel} hitSlop={12} className="flex-row items-center gap-1.5 pr-4">
          <MaterialCommunityIcons name="close-circle-outline" size={20} color={colors.textSecondary} />
          <Text style={actionBarStyles.cancelText}>Cancel</Text>
        </Pressable>

        <Text style={actionBarStyles.countText} numberOfLines={1}>
          {count > 0 ? `${count} selected` : 'Select items'}
        </Text>

        <Pressable
          onPress={onDelete}
          disabled={!canDelete}
          hitSlop={12}
          style={[actionBarStyles.deleteBtn, !canDelete && actionBarStyles.deleteBtnDisabled]}
        >
          <MaterialCommunityIcons
            name="trash-can-outline"
            size={16}
            color={canDelete ? '#fff' : colors.textMuted}
          />
          <Text style={[actionBarStyles.deleteText, !canDelete && actionBarStyles.deleteTextDisabled]}>
            {deleting ? 'Deleting…' : 'Delete'}
          </Text>
        </Pressable>
      </View>
    </Surface>
  )
}

const actionBarStyles = StyleSheet.create({
  pill: {
    position: 'absolute',
    left: 16,
    right: 16,
    bottom: 20,
    borderRadius: 9999,
    backgroundColor: colors.surface,
    shadowColor: '#191c1e',
    shadowOffset: { width: 0, height: 16 },
    shadowOpacity: 0.06,
    shadowRadius: 32,
    elevation: 8,
  },
  countText: { fontSize: 16, fontWeight: '700', color: colors.text, textAlign: 'center' },
  cancelText: { fontSize: 15, fontWeight: '500', color: colors.textSecondary },
  deleteBtn: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 4,
    backgroundColor: colors.error,
    borderRadius: 12,
    paddingHorizontal: 14,
    paddingVertical: 8,
    minWidth: 88,
    justifyContent: 'center',
  },
  deleteBtnDisabled: { backgroundColor: colors.surfaceVariant },
  deleteText: { fontSize: 14, fontWeight: '700', color: '#fff' },
  deleteTextDisabled: { color: colors.textMuted },
})

// ── Screen ─────────────────────────────────────────────────────────────────
export default function ProjectDetailScreen() {
  const { session } = useAuth()
  const { id: projectId } = useLocalSearchParams<{ id: string }>()
  const router = useRouter()
  const insets = useSafeAreaInsets()

  const { expenses, loading, isFetching, error, refetch } = useExpenses(projectId ?? '')
  const { projectBudget, projectStartDate, projectEndDate } = useProjectBudget(projectId ?? '')

  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set())
  const [selectionMode, setSelectionMode] = useState(false)
  const [deleting, setDeleting] = useState(false)
  const [snackbarMsg, setSnackbarMsg] = useState<string | null>(null)
  const currentUserEmail = session?.user?.email?.trim().toLowerCase() ?? ''
  const expenseById = useMemo(
    () => new Map(expenses.map((expense) => [expense.id, expense])),
    [expenses]
  )

  const canManageExpense = useCallback(
    (expense: { claimant?: string | null } | undefined) =>
      !!expense?.claimant &&
      currentUserEmail.length > 0 &&
      expense.claimant.trim().toLowerCase() === currentUserEmail,
    [currentUserEmail]
  )

  // ── Search state ─────────────────────────────────────────────────────────────
  const [searchText, setSearchText] = useState('')

  // ── Filter state ─────────────────────────────────────────────────────────────
  const [filter, setFilter] = useState<FilterCriteria>(DEFAULT_FILTER)
  const [showFilterModal, setShowFilterModal] = useState(false)

  // ── Expense type quick-filter (existing inline chips) ─────────────────────────
  const [activeType, setActiveType] = useState<string | null>(null)

  // ── Filter helpers ──────────────────────────────────────────────────────────
  const hasActiveFilters = isFilterActive(filter) || activeType !== null || searchText.length > 0
  const filterBadgeCount = activeFilterCount(filter)

  const clearSearch = useCallback(() => setSearchText(''), [])
  const clearTypeFilter = useCallback(() => setActiveType(null), [])

  const handleClearAllFilters = useCallback(() => {
    setFilter(DEFAULT_FILTER)
    setActiveType(null)
    setSearchText('')
  }, [])

  // ── Advanced client-side filter engine (useMemo — pure, no network) ──────────
  // Runs entirely in-memory; reacts instantly to any filter change.
  const filteredExpenses = useMemo(() => {
    let result = expenses

    // 1. Text search — matches claimant or description (case-insensitive)
    const q = searchText.trim().toLowerCase()
    if (q) {
      result = result.filter((exp) => {
        return (
          exp.claimant?.toLowerCase().includes(q) ||
          exp.description?.toLowerCase().includes(q)
        )
      })
    }

    // 2. Status filter — exact match on payment_status
    if (filter.status !== null) {
      result = result.filter((exp) => exp.payment_status === filter.status)
    }

    // 3. Date range filter — date_of_expense within [startDate, endDate]
    if (filter.startDate !== null) {
      result = result.filter((exp) => exp.date_of_expense >= filter.startDate!)
    }
    if (filter.endDate !== null) {
      result = result.filter((exp) => exp.date_of_expense <= filter.endDate!)
    }

    // 4. Amount range filter — amount_usd (live FX-converted) within [minAmount, maxAmount]
    if (filter.minAmount !== null) {
      result = result.filter((exp) => {
        const usd = exp.amount_usd ?? exp.amount
        return usd >= filter.minAmount!
      })
    }
    if (filter.maxAmount !== null) {
      result = result.filter((exp) => {
        const usd = exp.amount_usd ?? exp.amount
        return usd <= filter.maxAmount!
      })
    }

    // 5. Sort — applied last, after all filters
    const { field, order } = filter.sort
    const sorted = [...result].sort((a, b) => {
      let av: number, bv: number
      if (field === 'date_of_expense') {
        av = a.date_of_expense
        bv = b.date_of_expense
      } else {
        // Amount: use live FX-converted amount_usd, fall back to raw amount
        av = a.amount_usd ?? a.amount
        bv = b.amount_usd ?? b.amount
      }
      return order === 'asc' ? av - bv : bv - av
    })

    return sorted
  }, [expenses, searchText, filter, activeType])

  // ── Selection mode helpers ────────────────────────────────────────────────────
  const exitSelectionMode = useCallback(() => {
    lightImpact()
    LayoutAnimation.configureNext(LayoutAnimation.Presets.easeInEaseOut)
    setSelectionMode(false)
    setSelectedIds(new Set())
  }, [])

  const enterSelectionMode = useCallback((initialId: string) => {
    const expense = expenseById.get(initialId)
    if (!canManageExpense(expense)) {
      notificationWarning()
      Alert.alert('Read-only expense', 'You can only edit or delete expenses you submitted.')
      return
    }

    mediumImpact()
    LayoutAnimation.configureNext(LayoutAnimation.Presets.easeInEaseOut)
    setSelectionMode(true)
    setSelectedIds(new Set([initialId]))
  }, [canManageExpense, expenseById])

  const toggleSelect = useCallback((id: string) => {
    const expense = expenseById.get(id)
    if (!canManageExpense(expense)) {
      notificationWarning()
      Alert.alert('Read-only expense', 'You can only edit or delete expenses you submitted.')
      return
    }

    lightImpact()
    LayoutAnimation.configureNext(LayoutAnimation.Presets.easeInEaseOut)
    setSelectedIds((prev) => {
      const next = new Set(prev)
      if (next.has(id)) next.delete(id)
      else next.add(id)
      if (next.size === 0) setTimeout(() => exitSelectionMode(), 0)
      return next
    })
  }, [canManageExpense, expenseById, exitSelectionMode])

  // ── Batch delete ──────────────────────────────────────────────────────────────
  const handleBatchDelete = useCallback(() => {
    const ids = Array.from(selectedIds).filter((id) => canManageExpense(expenseById.get(id)))
    if (ids.length === 0) return
    notificationWarning()
    Alert.alert(
      `Delete ${ids.length} expense${ids.length > 1 ? 's' : ''}?`,
      'This action cannot be undone.',
      [
        { text: 'Cancel', style: 'cancel' },
        {
          text: 'Delete',
          style: 'destructive',
          onPress: async () => {
            setDeleting(true)
            try {
              await deleteMultipleExpenses(ids)
              notificationSuccess()
              setSnackbarMsg(`${ids.length} expense${ids.length > 1 ? 's' : ''} deleted.`)
              setSelectedIds(new Set())
              setSelectionMode(false)
              await refetch()
            } catch (err: any) {
              notificationError()
              setSnackbarMsg(err.message ?? 'Failed to delete expenses.')
            } finally {
              setDeleting(false)
            }
          },
        },
      ]
    )
  }, [canManageExpense, expenseById, selectedIds, refetch])

  const handleEditExpense = useCallback((expenseId: string) => {
    const expense = expenseById.get(expenseId)
    if (!canManageExpense(expense)) {
      notificationWarning()
      Alert.alert('Read-only expense', 'You can only edit or delete expenses you submitted.')
      return
    }

    lightImpact()
    router.push(`/(app)/project/${projectId}/edit-expense?expenseId=${expenseId}`)
  }, [canManageExpense, expenseById, router, projectId])

  const handleExpensePress = useCallback((id: string) => {
    if (selectionMode) toggleSelect(id)
    else handleEditExpense(id)
  }, [selectionMode, toggleSelect, handleEditExpense])

  const handleAddExpense = useCallback(() => {
    mediumImpact()
    router.push(`/(app)/project/${projectId}/add-expense`)
  }, [router, projectId])

  // ── Focus effects ────────────────────────────────────────────────────────────
  useFocusEffect(useCallback(() => { refetch() }, [refetch]))
  useFocusEffect(useCallback(() => () => exitSelectionMode(), [exitSelectionMode]))

  const showActionBar = selectionMode

  return (
    <>
      <Stack.Screen options={{ headerShown: false }} />

      <SafeAreaView style={styles.container} edges={['top', 'bottom']}>
        {/* Header */}
        <CustomScreenHeader
          title={
            selectionMode
              ? selectedIds.size > 0
                ? `${selectedIds.size} selected`
                : 'Select items'
              : 'Project Expenses'
          }
          onBack={() => router.back()}
        />

        {error && (
          <Surface style={styles.errorCard} elevation={1}>
            <View className="flex-row items-center justify-between">
              <Text variant="bodyMedium" style={{ color: colors.error, flex: 1 }}>{error}</Text>
              <Button mode="text" compact onPress={refetch}>Retry</Button>
            </View>
          </Surface>
        )}

        <FlatList
          data={filteredExpenses}
          keyExtractor={(item) => item.id.toString()}
          ListHeaderComponent={
            <>
              {/* Dashboard — always shows ALL expenses (unfiltered) */}
              <FinancialDashboard expenses={expenses} budget={projectBudget} />

              {/* Search + filter bar — hidden in selection mode */}
              {!selectionMode && (
                <View style={filterStyles.wrapper}>
                  {/* Row: search input + filter icon */}
                  <View style={filterStyles.searchRow}>
                    <View style={filterStyles.searchContainer}>
                      <MaterialCommunityIcons name="magnify" size={18} color={colors.textMuted} />
                      <TextInput
                        placeholder="Search expenses…"
                        placeholderTextColor={colors.textMuted}
                        value={searchText}
                        onChangeText={setSearchText}
                        style={filterStyles.searchInput}
                        autoCapitalize="none"
                        autoCorrect={false}
                        returnKeyType="search"
                      />
                      {searchText.length > 0 && (
                        <Pressable onPress={clearSearch} hitSlop={8}>
                          <MaterialCommunityIcons name="close-circle" size={16} color={colors.textMuted} />
                        </Pressable>
                      )}
                    </View>

                    {/* Filter icon button with badge */}
                    <Pressable
                      onPress={() => {
                        lightImpact()
                        setShowFilterModal(true)
                      }}
                      style={[
                        filterStyles.filterBtn,
                        hasActiveFilters && filterStyles.filterBtnActive,
                      ]}
                    >
                      <MaterialCommunityIcons
                        name="filter-variant"
                        size={18}
                        color={hasActiveFilters ? '#fff' : colors.textSecondary}
                      />
                      {filterBadgeCount > 0 && (
                        <View style={filterStyles.badge}>
                          <Text style={filterStyles.badgeText}>{filterBadgeCount}</Text>
                        </View>
                      )}
                    </Pressable>
                  </View>

                  {/* Expense type quick-filter chips */}
                  <ScrollView
                    horizontal
                    showsHorizontalScrollIndicator={false}
                    bounces={false}
                    style={filterStyles.chipScroll}
                    contentContainerStyle={filterStyles.chipRow}
                  >
                    <Pressable
                      onPress={clearTypeFilter}
                      style={[filterStyles.chip, !activeType ? filterStyles.chipActive : filterStyles.chipInactive]}
                    >
                      <Text style={[filterStyles.chipText, !activeType ? filterStyles.chipTextActive : filterStyles.chipTextInactive]}>
                        All
                      </Text>
                    </Pressable>

                    {EXPENSE_TYPE_OPTIONS.map((type) => {
                      const isActive = activeType === type
                      return (
                        <Pressable
                          key={type}
                          onPress={() => setActiveType(isActive ? null : type)}
                          style={[filterStyles.chip, isActive ? filterStyles.chipActive : filterStyles.chipInactive]}
                        >
                          <MaterialCommunityIcons
                            // @ts-ignore icon name fallback
                            name={expenseTypeIcons[type] ?? 'cash'}
                            size={14}
                            color={isActive ? '#fff' : colors.textSecondary}
                            style={{ marginRight: 5 }}
                          />
                          <Text style={[filterStyles.chipText, isActive ? filterStyles.chipTextActive : filterStyles.chipTextInactive]}>
                            {EXPENSE_TYPE_LABELS[type] ?? type}
                          </Text>
                        </Pressable>
                      )
                    })}
                  </ScrollView>
                </View>
              )}
            </>
          }
          renderItem={({ item }) => {
            // Apply activeType filter inline (quick-chip filter)
            if (activeType && item.expense_type !== activeType) return null
            return (
              <ExpenseCard
                item={item}
                selected={selectedIds.has(item.id)}
                selectionMode={selectionMode}
                onPress={() => handleExpensePress(item.id)}
                onLongPress={() => enterSelectionMode(item.id)}
              />
            )
          }}
          ListEmptyComponent={
            <View style={styles.emptyListContent}>
              {loading && expenses.length === 0 ? (
                <ActivityIndicator size="large" color={colors.primary} />
              ) : hasActiveFilters ? (
                <EmptyState
                  icon="file-search-outline"
                  title="No matching expenses"
                  subtitle="Try adjusting your search or filters."
                />
              ) : (
                <EmptyState
                  icon="receipt-text-outline"
                  title="No expenses yet"
                  subtitle="Tap the + button to add your first expense."
                />
              )}
            </View>
          }
          keyboardShouldPersistTaps="handled"
          keyboardDismissMode="on-drag"
          refreshControl={
            <RefreshControl
              refreshing={isFetching}
              onRefresh={refetch}
              colors={[colors.primary]}
              tintColor={colors.primary}
            />
          }
          contentContainerStyle={
            filteredExpenses.length === 0
              ? styles.emptyListContent
              : [styles.listContent, { paddingBottom: 88 + insets.bottom }]
          }
          ItemSeparatorComponent={() => <View style={styles.separator} />}
        />

        {/* FAB */}
        {!selectionMode && (
          <FAB
            icon="plus"
            style={[styles.fab, { bottom: 20 + insets.bottom }]}
            onPress={handleAddExpense}
          />
        )}

        {/* Contextual Action Bar */}
        {showActionBar && (
          <SelectionActionBar
            count={selectedIds.size}
            onCancel={exitSelectionMode}
            onDelete={handleBatchDelete}
            deleting={deleting}
          />
        )}

        {/* Snackbar */}
        {!!snackbarMsg && (
          <View style={[styles.snackbar, { bottom: 20 + insets.bottom }]}>
            <Surface style={styles.snackbarSurface} elevation={3}>
              <Text style={styles.snackbarText}>{snackbarMsg}</Text>
              <Pressable onPress={() => setSnackbarMsg(null)} hitSlop={12}>
                <MaterialCommunityIcons name="close" size={18} color={colors.textSecondary} />
              </Pressable>
            </Surface>
          </View>
        )}
      </SafeAreaView>

      {/* Advanced Filter Bottom Sheet */}
      <ExpenseFilterModal
        visible={showFilterModal}
        criteria={filter}
        onChange={setFilter}
        onClearAll={handleClearAllFilters}
        onApply={() => setShowFilterModal(false)}
        projectStartDate={projectStartDate}
        projectEndDate={projectEndDate}
      />
    </>
  )
}

const styles = StyleSheet.create({
  container: { flex: 1, backgroundColor: colors.background },
  errorCard: {
    margin: 16, marginBottom: 0, padding: 16, borderRadius: 16, backgroundColor: colors.errorBg,
  },
  listContent: { paddingHorizontal: 16, flexGrow: 1 },
  emptyListContent: { flexGrow: 1, paddingHorizontal: 16 },
  separator: { height: 10 },
  fab: { position: 'absolute', right: 20, backgroundColor: colors.primary },
  checkOverlay: {
    position: 'absolute', top: 10, right: 10, width: 44, height: 44,
    alignItems: 'center', justifyContent: 'center',
  },
  checkCircle: {
    width: 22, height: 22, borderRadius: 11, alignItems: 'center', justifyContent: 'center',
  },
  checkCircleSelected: { backgroundColor: colors.primary },
  checkCircleUnselected: { backgroundColor: 'transparent', borderWidth: 2, borderColor: colors.border },
  snackbar: { position: 'absolute', left: 16, right: 16 },
  snackbarSurface: {
    flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between',
    padding: 14, borderRadius: 12, backgroundColor: colors.surface, gap: 8,
  },
  snackbarText: { flex: 1, fontSize: 14, fontWeight: '500', color: colors.text },
})
