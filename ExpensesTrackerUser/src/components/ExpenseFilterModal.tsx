/**
 * ExpenseFilterModal.tsx — Advanced filter bottom sheet for expense search.
 *
 * Controls:
 *  - Payment Status: single-select pills (All / Pending / Approved / Rejected)
 *  - Date Range: from/to date pickers (reuses DatePickerModal)
 *  - Amount Range: min/max TextInput (numberDecimal), validated client-side
 *  - Sort: directional chip pairs (Date ▲/▼ / Amount ▲/▼)
 *
 * All state is written directly to `criteria` / `setCriteria` props so the
 * parent can use the values for client-side filtering.
 */
import { useState, useCallback } from 'react'
import {
  Modal,
  View,
  Text,
  ScrollView,
  TextInput,
  Pressable,
  StyleSheet,
  Platform,
  KeyboardAvoidingView,
} from 'react-native'
import { Surface } from 'react-native-paper'
import MaterialCommunityIcons from '@expo/vector-icons/MaterialCommunityIcons'
import { colors } from '../theme'
import { DatePickerModal } from './DatePickerModal'
import {
  FilterCriteria,
  PAYMENT_STATUS_OPTIONS,
  type SortField,
  type SortOrder,
} from '../types/expense'
import { lightImpact } from '../utils/haptics'

// ─── Display helpers ────────────────────────────────────────────────────────────

const STATUS_LABELS: Record<string, string> = {
  PENDING:  'Pending',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
  PAID:     'Paid',
}

function formatDate(ts: number | null): string {
  if (!ts) return ''
  return new Date(ts).toLocaleDateString('en-US', {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
  })
}

// ─── Props ─────────────────────────────────────────────────────────────────────

interface ExpenseFilterModalProps {
  visible:       boolean
  criteria:       FilterCriteria
  onChange:       (c: FilterCriteria) => void
  onClearAll:     () => void
  onApply:        () => void
  /** Min selectable date for the from-picker (e.g. project start). Pass null for no bound. */
  projectStartDate?: number | null
  /** Max selectable date for the to-picker (e.g. project end). Pass null for no bound. */
  projectEndDate?:   number | null
}

// ─── Component ─────────────────────────────────────────────────────────────────

export function ExpenseFilterModal({
  visible,
  criteria,
  onChange,
  onClearAll,
  onApply,
  projectStartDate,
  projectEndDate,
}: ExpenseFilterModalProps) {
  const [localMin, setLocalMin]   = useState<string>(
    criteria.minAmount?.toString() ?? '',
  )
  const [localMax, setLocalMax]   = useState<string>(
    criteria.maxAmount?.toString() ?? '',
  )
  const [amountError, setAmountError] = useState<string | null>(null)

  // ── Date picker state ────────────────────────────────────────────────────────
  const [showFromPicker, setShowFromPicker] = useState(false)
  const [showToPicker,   setShowToPicker]   = useState(false)

  // ── Status ───────────────────────────────────────────────────────────────────
  const handleStatusPress = useCallback(
    (status: FilterCriteria['status']) => {
      lightImpact()
      onChange({ ...criteria, status })
    },
    [criteria, onChange],
  )

  // ── Date range ────────────────────────────────────────────────────────────────
  const handleFromDate = useCallback(
    (ts: number) => {
      onChange({ ...criteria, startDate: ts })
    },
    [criteria, onChange],
  )

  const handleToDate = useCallback(
    (ts: number) => {
      onChange({ ...criteria, endDate: ts })
    },
    [criteria, onChange],
  )

  const clearFromDate = useCallback(() => {
    onChange({ ...criteria, startDate: null })
  }, [criteria, onChange])

  const clearToDate = useCallback(() => {
    onChange({ ...criteria, endDate: null })
  }, [criteria, onChange])

  // ── Amount range ──────────────────────────────────────────────────────────────
  const handleApply = useCallback(() => {
    const min = localMin.trim() ? parseFloat(localMin) : null
    const max = localMax.trim() ? parseFloat(localMax) : null

    if (min !== null && max !== null && min > max) {
      setAmountError('Minimum cannot exceed maximum')
      return
    }
    setAmountError(null)

    onChange({ ...criteria, minAmount: min, maxAmount: max })
    onApply()
  }, [localMin, localMax, criteria, onChange, onApply])

  const handleClearAll = useCallback(() => {
    lightImpact()
    setLocalMin('')
    setLocalMax('')
    setAmountError(null)
    onClearAll()
  }, [onClearAll])

  // ── Sort ─────────────────────────────────────────────────────────────────────
  const handleSort = useCallback(
    (field: SortField, order: SortOrder) => {
      lightImpact()
      onChange({ ...criteria, sort: { field, order } })
    },
    [criteria, onChange],
  )

  // ── Sync local amount state when modal opens ─────────────────────────────────
  // (local state lets us validate before committing to criteria)

  return (
    <>
      <Modal
        visible={visible}
        transparent
        animationType="slide"
        onRequestClose={onApply}
        statusBarTranslucent
      >
        {/* Scrim — absolute-fill overlay covers the ENTIRE screen */}
        <Pressable style={s.scrim} onPress={onApply} />

        {/* Bottom sheet — sits at the bottom, naturally above the scrim in z-order */}
        <KeyboardAvoidingView
          behavior={Platform.OS === 'ios' ? 'padding' : undefined}
          style={s.keyboardWrapper}
        >
          <Surface style={s.sheet} elevation={3}>
            {/* Drag handle */}
            <View style={s.handle} />

            {/* Header */}
            <View style={s.header}>
              <Text style={s.title}>Filter & Sort</Text>
              <Pressable onPress={onApply} hitSlop={12} style={s.closeBtn}>
                <MaterialCommunityIcons
                  name="close"
                  size={20}
                  color={colors.textSecondary}
                />
              </Pressable>
            </View>

            <ScrollView
              style={s.scrollView}
              contentContainerStyle={s.scrollContent}
              showsVerticalScrollIndicator={false}
              keyboardShouldPersistTaps="handled"
            >
              {/* ── 1. Payment Status ───────────────────────────────────────── */}
              <Text style={s.sectionLabel}>Payment Status</Text>
              <ScrollView
                horizontal
                showsHorizontalScrollIndicator={false}
                contentContainerStyle={s.chipRow}
              >
                {/* All */}
                <Pressable
                  onPress={() => handleStatusPress(null)}
                  style={[
                    s.pill,
                    !criteria.status ? s.pillActive : s.pillInactive,
                  ]}
                >
                  <Text
                    style={[
                      s.pillText,
                      !criteria.status ? s.pillTextActive : s.pillTextInactive,
                    ]}
                  >
                    All
                  </Text>
                </Pressable>

                {PAYMENT_STATUS_OPTIONS.map((s2) => (
                  <Pressable
                    key={s2}
                    onPress={() => handleStatusPress(s2)}
                    style={[
                      s.pill,
                      criteria.status === s2 ? s.pillActive : s.pillInactive,
                    ]}
                  >
                    <Text
                      style={[
                        s.pillText,
                        criteria.status === s2
                          ? s.pillTextActive
                          : s.pillTextInactive,
                      ]}
                    >
                      {STATUS_LABELS[s2] ?? s2}
                    </Text>
                  </Pressable>
                ))}
              </ScrollView>

              {/* ── 2. Date Range ───────────────────────────────────────────── */}
              <Text style={s.sectionLabel}>Date Range</Text>
              <View style={s.dateRow}>
                {/* From */}
                <Pressable
                  onPress={() => setShowFromPicker(true)}
                  style={s.dateChip}
                >
                  <MaterialCommunityIcons
                    name="calendar-outline"
                    size={15}
                    color={
                      criteria.startDate
                        ? colors.primary
                        : colors.textMuted
                    }
                  />
                  <Text
                    style={[
                      s.dateChipText,
                      criteria.startDate ? { color: colors.primary } : null,
                    ]}
                  >
                    {criteria.startDate
                      ? formatDate(criteria.startDate)
                      : 'From date'}
                  </Text>
                  {criteria.startDate && (
                    <Pressable
                      onPress={clearFromDate}
                      hitSlop={6}
                      style={{ marginLeft: 4 }}
                    >
                      <MaterialCommunityIcons
                        name="close-circle"
                        size={14}
                        color={colors.textMuted}
                      />
                    </Pressable>
                  )}
                </Pressable>

                <Text style={s.dateDash}>—</Text>

                {/* To */}
                <Pressable
                  onPress={() => setShowToPicker(true)}
                  style={s.dateChip}
                >
                  <MaterialCommunityIcons
                    name="calendar-outline"
                    size={15}
                    color={
                      criteria.endDate ? colors.primary : colors.textMuted
                    }
                  />
                  <Text
                    style={[
                      s.dateChipText,
                      criteria.endDate ? { color: colors.primary } : null,
                    ]}
                  >
                    {criteria.endDate
                      ? formatDate(criteria.endDate)
                      : 'To date'}
                  </Text>
                  {criteria.endDate && (
                    <Pressable
                      onPress={clearToDate}
                      hitSlop={6}
                      style={{ marginLeft: 4 }}
                    >
                      <MaterialCommunityIcons
                        name="close-circle"
                        size={14}
                        color={colors.textMuted}
                      />
                    </Pressable>
                  )}
                </Pressable>
              </View>

              {/* ── 3. Amount Range ──────────────────────────────────────────── */}
              <Text style={s.sectionLabel}>Amount (USD)</Text>
              <View style={s.amountRow}>
                {/* Min */}
                <View style={s.amountInputWrapper}>
                  <Text style={s.currencyPrefix}>$</Text>
                  <TextInput
                    placeholder="Min"
                    placeholderTextColor={colors.textMuted}
                    value={localMin}
                    onChangeText={(t) => {
                      setLocalMin(t)
                      setAmountError(null)
                    }}
                    keyboardType="decimal-pad"
                    style={s.amountInput}
                  />
                </View>

                <Text style={s.dateDash}>—</Text>

                {/* Max */}
                <View style={s.amountInputWrapper}>
                  <Text style={s.currencyPrefix}>$</Text>
                  <TextInput
                    placeholder="Max"
                    placeholderTextColor={colors.textMuted}
                    value={localMax}
                    onChangeText={(t) => {
                      setLocalMax(t)
                      setAmountError(null)
                    }}
                    keyboardType="decimal-pad"
                    style={s.amountInput}
                  />
                </View>
              </View>

              {amountError && (
                <Text style={s.amountError}>{amountError}</Text>
              )}

              {/* ── 4. Sort ─────────────────────────────────────────────────── */}
              <Text style={s.sectionLabel}>Sort By</Text>

              {/* Dimension: Date / Amount */}
              <View style={s.chipRow}>
                <Pressable
                  onPress={() =>
                    handleSort(
                      criteria.sort.field === 'amount'
                        ? 'date_of_expense'
                        : criteria.sort.field,
                      criteria.sort.order,
                    )
                  }
                  style={[
                    s.pill,
                    criteria.sort.field === 'date_of_expense'
                      ? s.pillActive
                      : s.pillInactive,
                  ]}
                >
                  <MaterialCommunityIcons
                    name="calendar-outline"
                    size={13}
                    color={
                      criteria.sort.field === 'date_of_expense'
                        ? '#fff'
                        : colors.textSecondary
                    }
                  />
                  <Text
                    style={[
                      s.pillText,
                      criteria.sort.field === 'date_of_expense'
                        ? s.pillTextActive
                        : s.pillTextInactive,
                    ]}
                  >
                    Date
                  </Text>
                </Pressable>

                <Pressable
                  onPress={() =>
                    handleSort(
                      criteria.sort.field === 'date_of_expense'
                        ? 'amount'
                        : criteria.sort.field,
                      criteria.sort.order,
                    )
                  }
                  style={[
                    s.pill,
                    criteria.sort.field === 'amount'
                      ? s.pillActive
                      : s.pillInactive,
                  ]}
                >
                  <MaterialCommunityIcons
                    name="cash-multiple"
                    size={13}
                    color={
                      criteria.sort.field === 'amount'
                        ? '#fff'
                        : colors.textSecondary
                    }
                  />
                  <Text
                    style={[
                      s.pillText,
                      criteria.sort.field === 'amount'
                        ? s.pillTextActive
                        : s.pillTextInactive,
                    ]}
                  >
                    Amount
                  </Text>
                </Pressable>
              </View>

              {/* Direction: ▲ Asc / ▼ Desc */}
              <View style={[s.chipRow, { marginTop: 8 }]}>
                <Pressable
                  onPress={() =>
                    handleSort(criteria.sort.field, 'asc')
                  }
                  style={[
                    s.pill,
                    s.pillSmall,
                    criteria.sort.order === 'asc'
                      ? s.pillActive
                      : s.pillInactive,
                  ]}
                >
                  <MaterialCommunityIcons
                    name="arrow-up"
                    size={13}
                    color={
                      criteria.sort.order === 'asc'
                        ? '#fff'
                        : colors.textSecondary
                    }
                  />
                  <Text
                    style={[
                      s.pillTextSmall,
                      criteria.sort.order === 'asc'
                        ? s.pillTextActive
                        : s.pillTextInactive,
                    ]}
                  >
                    {criteria.sort.field === 'date_of_expense'
                      ? 'Oldest / Lowest'
                      : 'Lowest'}
                  </Text>
                </Pressable>

                <Pressable
                  onPress={() =>
                    handleSort(criteria.sort.field, 'desc')
                  }
                  style={[
                    s.pill,
                    s.pillSmall,
                    criteria.sort.order === 'desc'
                      ? s.pillActive
                      : s.pillInactive,
                  ]}
                >
                  <MaterialCommunityIcons
                    name="arrow-down"
                    size={13}
                    color={
                      criteria.sort.order === 'desc'
                        ? '#fff'
                        : colors.textSecondary
                    }
                  />
                  <Text
                    style={[
                      s.pillTextSmall,
                      criteria.sort.order === 'desc'
                        ? s.pillTextActive
                        : s.pillTextInactive,
                    ]}
                  >
                    {criteria.sort.field === 'date_of_expense'
                      ? 'Newest / Highest'
                      : 'Highest'}
                  </Text>
                </Pressable>
              </View>
            </ScrollView>

            {/* Action buttons */}
            <View style={s.footer}>
              <Pressable onPress={handleClearAll} style={s.clearBtn}>
                <Text style={s.clearBtnText}>Clear All</Text>
              </Pressable>
              <Pressable onPress={handleApply} style={s.applyBtn}>
                <Text style={s.applyBtnText}>Apply Filters</Text>
              </Pressable>
            </View>
          </Surface>
        </KeyboardAvoidingView>
      </Modal>

      {/* From Date Picker */}
      <DatePickerModal
        visible={showFromPicker}
        value={criteria.startDate}
        onConfirm={(ts) => {
          handleFromDate(ts)
          setShowFromPicker(false)
        }}
        onCancel={() => setShowFromPicker(false)}
        minimumDate={projectStartDate ?? null}
        maximumDate={criteria.endDate ?? projectEndDate ?? null}
      />

      {/* To Date Picker */}
      <DatePickerModal
        visible={showToPicker}
        value={criteria.endDate}
        onConfirm={(ts) => {
          handleToDate(ts)
          setShowToPicker(false)
        }}
        onCancel={() => setShowToPicker(false)}
        minimumDate={criteria.startDate ?? projectStartDate ?? null}
        maximumDate={projectEndDate ?? null}
      />
    </>
  )
}

// ─── Styles ─────────────────────────────────────────────────────────────────────

const s = StyleSheet.create({
  // Scrim — absoluteFill covers the ENTIRE screen (top-to-bottom, left-to-right)
  // Absolutely positioned within the Modal, so it overlays everything beneath it
  scrim: {
    ...StyleSheet.absoluteFillObject,
    backgroundColor: 'rgba(0,0,0,0.45)',
  },
  // KeyboardAvoidingView — sits at the bottom of the screen (default flex column behavior)
  keyboardWrapper: {
    flex: 1,
    justifyContent: 'flex-end',
  },
  sheet: {
    backgroundColor: colors.surface,
    borderTopLeftRadius: 24,
    borderTopRightRadius: 24,
    paddingHorizontal: 20,
    paddingTop: 12,
    paddingBottom: 32,
    maxHeight: '85%',
  },
  handle: {
    width: 36,
    height: 5,
    borderRadius: 3,
    backgroundColor: '#CBD5E1',
    alignSelf: 'center',
    marginBottom: 16,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginBottom: 20,
  },
  title: {
    fontSize: 18,
    fontWeight: '700',
    color: colors.text,
  },
  closeBtn: {
    width: 36,
    height: 36,
    alignItems: 'center',
    justifyContent: 'center',
  },
  scrollView: {
    maxHeight: 440,
  },
  scrollContent: {
    paddingBottom: 8,
  },

  // Section
  sectionLabel: {
    fontSize: 12,
    fontWeight: '600',
    color: colors.textSecondary,
    textTransform: 'uppercase',
    letterSpacing: 0.8,
    marginBottom: 10,
    marginTop: 16,
  },

  // Status pills
  chipRow: {
    flexDirection: 'row',
    gap: 8,
    flexWrap: 'nowrap',
    paddingRight: 4,
  },
  pill: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 5,
    paddingHorizontal: 14,
    paddingVertical: 8,
    borderRadius: 9999,
    borderWidth: 1.5,
  },
  pillSmall: {
    paddingHorizontal: 12,
    paddingVertical: 7,
  },
  pillActive: {
    backgroundColor: colors.primary,
    borderColor: colors.primary,
  },
  pillInactive: {
    backgroundColor: colors.surfaceVariant,
    borderColor: colors.border,
  },
  pillText: {
    fontSize: 13,
    fontWeight: '500',
  },
  pillTextSmall: {
    fontSize: 12,
    fontWeight: '500',
  },
  pillTextActive: {
    color: '#FFFFFF',
  },
  pillTextInactive: {
    color: colors.textSecondary,
  },

  // Date range
  dateRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
  },
  dateChip: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
    backgroundColor: colors.surfaceVariant,
    borderRadius: 12,
    borderWidth: 1,
    borderColor: colors.border,
    paddingHorizontal: 12,
    paddingVertical: 10,
  },
  dateChipText: {
    flex: 1,
    fontSize: 13,
    color: colors.textMuted,
  },
  dateDash: {
    fontSize: 14,
    color: colors.textMuted,
    fontWeight: '500',
  },

  // Amount range
  amountRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
  },
  amountInputWrapper: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    backgroundColor: colors.surfaceVariant,
    borderRadius: 12,
    borderWidth: 1,
    borderColor: colors.border,
    paddingHorizontal: 12,
  },
  currencyPrefix: {
    fontSize: 14,
    color: colors.textSecondary,
    fontWeight: '500',
    marginRight: 4,
  },
  amountInput: {
    flex: 1,
    fontSize: 14,
    color: colors.text,
    paddingVertical: 10,
  },
  amountError: {
    fontSize: 12,
    color: colors.error,
    marginTop: 6,
  },

  // Footer
  footer: {
    flexDirection: 'row',
    gap: 12,
    marginTop: 20,
    paddingTop: 16,
    borderTopWidth: 1,
    borderTopColor: colors.border,
  },
  clearBtn: {
    flex: 1,
    paddingVertical: 14,
    borderRadius: 12,
    borderWidth: 1.5,
    borderColor: colors.border,
    alignItems: 'center',
  },
  clearBtnText: {
    fontSize: 15,
    fontWeight: '600',
    color: colors.textSecondary,
  },
  applyBtn: {
    flex: 1,
    paddingVertical: 14,
    borderRadius: 12,
    backgroundColor: colors.primary,
    alignItems: 'center',
  },
  applyBtnText: {
    fontSize: 15,
    fontWeight: '700',
    color: '#FFFFFF',
  },
})
