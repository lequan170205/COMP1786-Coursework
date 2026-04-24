import { useState, useEffect, useRef, useCallback } from 'react'
import React from 'react'
import {
  View,
  ScrollView,
  StyleSheet,
  KeyboardAvoidingView,
  Platform,
  Alert,
  Pressable,
  ActivityIndicator,
} from 'react-native'
import { SafeAreaView } from 'react-native-safe-area-context'
import {
  Text,
  TextInput,
  Button,
  Snackbar,
  HelperText,
  Surface,
} from 'react-native-paper'
import { useRouter } from 'expo-router'
import * as Crypto from 'expo-crypto'
import MaterialCommunityIcons from '@expo/vector-icons/MaterialCommunityIcons'
import {
  lightImpact,
  mediumImpact,
  notificationError,
  notificationSuccess,
  notificationWarning,
} from '../utils/haptics'
import { supabase } from '../lib/supabase'
import { useAuth } from '../context/AuthContext'
import { ChipSelector } from './ChipSelector'
import { DatePickerModal } from './DatePickerModal'
import { useCurrencyConverter } from '../hooks/useCurrencyConverter'
import { deleteExpense } from '../hooks/useExpenses'
import { useLocation } from '../hooks/useLocation'
import { useReceipt, getSignedReceiptUrl, normalizeReceiptPath } from '../hooks/useReceipt'
import { ReceiptPreview } from './ui'
import {
  CURRENCY_OPTIONS,
  EXPENSE_TYPE_OPTIONS,
  PAYMENT_METHOD_OPTIONS,
  PAYMENT_STATUS_OPTIONS,
} from '../types/expense'
import type { Expense } from '../types/expense'
import {
  isBudgetExceeded,
  getRemainingBudget,
  formatCurrencyUsd,
  getTotalExpensesUsd,
} from '../utils/financeUtils'

export type FormMode = 'add' | 'edit'

export interface ExpenseFormProps {
  mode: FormMode
  expense?: Expense | null
  projectId?: string
  projectBudget: number
  existingExpenses: Expense[]
  /** Unix ms timestamp of the project start date. */
  projectStartDate: number | null
  /** Unix ms timestamp of the project end date. Null means no upper bound. */
  projectEndDate: number | null
  /** Called when an OCC conflict is detected so the parent can refetch latest data. */
  onConflict?: () => void
}

export function ExpenseForm({
  mode,
  expense,
  projectId,
  projectBudget,
  existingExpenses,
  projectStartDate,
  projectEndDate,
  onConflict,
}: ExpenseFormProps) {
  const router = useRouter()
  const { session } = useAuth()

  const initial = expense ?? null

  const [amount, setAmount] = useState(initial ? String(initial.amount) : '')
  const [currency, setCurrency] = useState<typeof CURRENCY_OPTIONS[number] | null>(
    (initial?.currency as typeof CURRENCY_OPTIONS[number]) ?? null
  )
  const [expenseType, setExpenseType] = useState<typeof EXPENSE_TYPE_OPTIONS[number] | null>(
    (initial?.expense_type as typeof EXPENSE_TYPE_OPTIONS[number]) ?? null
  )
  const [paymentMethod, setPaymentMethod] = useState<typeof PAYMENT_METHOD_OPTIONS[number] | null>(
    (initial?.payment_method as typeof PAYMENT_METHOD_OPTIONS[number]) ?? null
  )
  const [dateOfExpense, setDateOfExpense] = useState<Date>(
    initial ? new Date(initial.date_of_expense) : new Date()
  )
  const [showDatePicker, setShowDatePicker] = useState(false)
  const [description, setDescription] = useState(initial?.description ?? '')
  const [paymentStatus, setPaymentStatus] = useState<typeof PAYMENT_STATUS_OPTIONS[number]>(
    (initial?.payment_status as typeof PAYMENT_STATUS_OPTIONS[number]) ?? 'Pending'
  )
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState(false)

  // ── Location state ───────────────────────────────────────────────────────
  const [location, setLocation]       = useState(initial?.location ?? '')
  const [latitude, setLatitude]        = useState<number | null>(initial?.latitude ?? null)
  const [longitude, setLongitude]      = useState<number | null>(initial?.longitude ?? null)

  // ── Receipt state ────────────────────────────────────────────────────────
  const [receiptPath, setReceiptPath] = useState<string | null>(
    normalizeReceiptPath(initial?.receipt_image_path)
  )
  const [remoteReceiptUri, setRemoteReceiptUri] = useState<string | null>(null)
  const [receiptPreviewLoading, setReceiptPreviewLoading] = useState(false)
  
  const [amountError, setAmountError] = useState<string | null>(null)
  const [typeError, setTypeError] = useState(false)
  const [methodError, setMethodError] = useState(false)
  const [budgetError, setBudgetError] = useState<string | null>(null)
  const [dateError, setDateError]     = useState<string | null>(null)

  const claimant = session?.user?.email ?? ''
  const parsedAmount = parseFloat(amount) || 0
  const { convertedAmount, isConverting } = useCurrencyConverter(
    parsedAmount,
    currency ?? 'USD'
  )

  // ── Location hook ────────────────────────────────────────────────────────
  const {
    location: autoLocation,
    latitude: autoLat,
    longitude: autoLng,
    loading: locLoading,
    error: locError,
    detect: detectLocation,
  } = useLocation()

  const handleReceiptPick = useCallback(() => {
    setIsDirty(true)
  }, [])

  // ── Receipt hook ─────────────────────────────────────────────────────────
  const {
    localReceiptUri,
    loading: uploadLoading,
    uploadError,
    pickFromCamera,
    pickFromGallery,
    clearReceipt,
    uploadSelectedReceipt,
    deleteStoredReceipt,
  } = useReceipt({
    onPick: handleReceiptPick,
  })

  const receiptDisplayUri: string | null = localReceiptUri ?? remoteReceiptUri

  // ── Location GPS result sync ─────────────────────────────────────────────
  // Problem: autoLocation autoLat autoLng are useState hooks INSIDE useLocation.
  // They start as null on mount, then update asynchronously after detect().
  // Without a guard, this effect fires on mount (when they are null) AND after
  // the GPS resolves. The fix: track whether detect() has been called at all.
  // We use a ref so it doesn't cause re-renders, and the effect itself guards
  // on locLoading transitioning false→true→false (GPS resolved).
  const detectTriggeredRef = useRef(false)

  React.useEffect(() => {
    if (!detectTriggeredRef.current) return // guard: ignore initial null mount
    if (locLoading) return               // guard: ignore while spinner is showing
    // GPS just resolved — fill form fields
    if (autoLocation !== null) setLocation(autoLocation)
    if (autoLat !== null)    setLatitude(autoLat)
    if (autoLng !== null)    setLongitude(autoLng)
  }, [locLoading, autoLocation, autoLat, autoLng])

  // Mark detect as triggered right before calling detect()
  const handleDetectLocation = useCallback(async () => {
    lightImpact()
    detectTriggeredRef.current = true
    await detectLocation()
  }, [detectLocation])

  // Resolved location for display — auto-detected takes priority over manual entry
  const resolvedLocation: string = autoLocation ?? location

  // ── Dirty flag ─────────────────────────────────────────────────────────────
  // Tracks whether the user has made an unsaved local change to the form.
  // Only when true will handleSubmit attempt a Push to Supabase.
  // MUST remain false on initial load — sync effect explicitly resets it to false.
  const [isDirty, setIsDirty] = useState(false)

  // ── Last known server version ──────────────────────────────────────────────
  // Stored in a ref (not state) so handleSubmit can read it synchronously
  // without stale-closure risk. Written by the sync effect on every pull.
  const lastKnownVersionRef = useRef(expense?.version ?? 0)

  // ── Sync effect ───────────────────────────────────────────────────────────
  // Runs whenever the expense prop is replaced (e.g. after onConflict refetch).
  // Re-aligns ALL local form fields to match the freshly pulled server row AND
  // resets the dirty flag so the form does not try to push stale local edits.
  useEffect(() => {
    if (!expense) return
    lastKnownVersionRef.current = expense.version

    setAmount(String(expense.amount))
    setCurrency((expense.currency as typeof CURRENCY_OPTIONS[number]) ?? null)
    setExpenseType((expense.expense_type as typeof EXPENSE_TYPE_OPTIONS[number]) ?? null)
    setPaymentMethod((expense.payment_method as typeof PAYMENT_METHOD_OPTIONS[number]) ?? null)
    setDateOfExpense(new Date(expense.date_of_expense))
    setDescription(expense.description ?? '')
    setPaymentStatus((expense.payment_status as typeof PAYMENT_STATUS_OPTIONS[number]) ?? 'Pending')
    setIsDirty(false)

    // ── Location & Receipt: sync from existing expense ──────────────────────
    setLocation(expense.location ?? '')
    setLatitude(expense.latitude ?? null)
    setLongitude(expense.longitude ?? null)
    setReceiptPath(normalizeReceiptPath(expense.receipt_image_path))
    clearReceipt()
  }, [expense?.id, expense?.updated_at, expense?.version, clearReceipt])

  useEffect(() => {
    let isActive = true

    if (localReceiptUri) {
      setRemoteReceiptUri(null)
      setReceiptPreviewLoading(false)
      return () => {
        isActive = false
      }
    }

    if (!receiptPath) {
      setRemoteReceiptUri(null)
      setReceiptPreviewLoading(false)
      return () => {
        isActive = false
      }
    }

    setReceiptPreviewLoading(true)
    getSignedReceiptUrl(receiptPath)
      .then((signedUrl) => {
        if (!isActive) return
        setRemoteReceiptUri(signedUrl)
      })
      .finally(() => {
        if (isActive) {
          setReceiptPreviewLoading(false)
        }
      })

    return () => {
      isActive = false
    }
  }, [receiptPath, localReceiptUri])

  /** Formats the project date range for display in error messages. */
  const getDateBoundsMessage = (): string => {
    if (projectStartDate == null) return ''
    const start = new Date(projectStartDate).toLocaleDateString('en-US', {
      month: 'short', day: 'numeric', year: 'numeric',
    })
    if (projectEndDate == null) {
      return `Expense date cannot be before ${start}.`
    }
    const end = new Date(projectEndDate).toLocaleDateString('en-US', {
      month: 'short', day: 'numeric', year: 'numeric',
    })
    return `Expense date must be between ${start} and ${end}.`
  }

  const validate = (): boolean => {
    let valid = true
    const parsed = parseFloat(amount)
    if (!amount.trim() || isNaN(parsed) || parsed <= 0) {
      setAmountError('Please enter a valid amount greater than 0.')
      valid = false
    } else {
      setAmountError(null)
    }
    if (!expenseType) { setTypeError(true); valid = false } else { setTypeError(false) }
    if (!paymentMethod) { setMethodError(true); valid = false } else { setMethodError(false) }

    // Date bounds: expense date must fall within the project's active window
    const expenseTs = dateOfExpense.getTime()
    const belowMin =
      projectStartDate != null && expenseTs < projectStartDate
    const aboveMax =
      projectEndDate != null && expenseTs > projectEndDate
    if (belowMin || aboveMax) {
      setDateError(getDateBoundsMessage())
      valid = false
    } else {
      setDateError(null)
    }

    return valid
  }

  const handleSubmit = async () => {
    if (!validate()) {
      notificationWarning()
      return
    }

    // ── Dirty flag guard ──────────────────────────────────────────────────────
    // Only push if the user actually changed something. This prevents the
    // sync effect (which resets form fields after a pull) from triggering
    // a spurious push: the sync effect sets isDirty = false, so if the user
    // makes no changes after seeing the conflict, handleSubmit short-circuits.
    if (mode === 'edit' && !isDirty) {
      router.back()
      return
    }

    const newAmountUsd = convertedAmount ?? parsedAmount
    const currentTotal = getTotalExpensesUsd(existingExpenses)

    if (mode === 'add') {
      if (isBudgetExceeded(currentTotal, newAmountUsd, projectBudget)) {
        setBudgetError(
          `Cannot exceed remaining budget: ${formatCurrencyUsd(getRemainingBudget(currentTotal, projectBudget))}`
        )
        notificationWarning()
        return
      }
    } else {
      const previousAmount = expense?.amount_usd ?? expense?.amount ?? 0
      const adjustedTotal = currentTotal - previousAmount
      if (isBudgetExceeded(adjustedTotal, newAmountUsd, projectBudget)) {
        setBudgetError(
          `Cannot exceed remaining budget: ${formatCurrencyUsd(getRemainingBudget(adjustedTotal, projectBudget))}`
        )
        notificationWarning()
        return
      }
    }

    setBudgetError(null)
    setSubmitting(true)
    setError(null)
    mediumImpact()

    const now = Date.now()
    const basePayload = {
      date_of_expense: dateOfExpense.getTime(),
      amount: parseFloat(amount),
      amount_usd: convertedAmount ?? null,
      currency: currency ?? 'USD',
      expense_type: expenseType,
      payment_method: paymentMethod,
      claimant,
      payment_status: paymentStatus,
      description: description.trim() || null,
      location: resolvedLocation.trim() || null,
      latitude: latitude,
      longitude: longitude,
      updated_at: now,
    }

    let sbError: Error | null = null
    let partialWarning: string | null = null

    if (mode === 'edit' && expense) {
      // ── Pull-before-push: live version re-check ────────────────────────────
      // Even though onConflict re-syncs the form state, a stale closure could
      // still carry an old version. One final SELECT before the UPDATE closes
      // that window: if the server version is newer, abort immediately rather
      // than sending a doomed UPDATE that would return 0 matched rows.
      const { data: live } = await supabase
        .from('expenses')
        .select('version')
        .eq('id', expense.id)
        .single()

      const liveVersion = live?.version ?? lastKnownVersionRef.current

      if (liveVersion !== lastKnownVersionRef.current) {
        // Server has been updated since we last pulled (e.g. another client).
        // Do NOT update local lastKnownVersionRef — we want the next pull to
        // bring the authoritative state. Show conflict, trigger full refetch.
        setSubmitting(false)
        notificationError()
        Alert.alert(
          'Out of Sync',
          'This expense was modified while you were editing. The latest data will now be loaded.',
          [{ text: 'OK', onPress: onConflict }]
        )
        return
      }

      const previousReceiptPath = normalizeReceiptPath(expense.receipt_image_path)
      let nextReceiptPath = receiptPath ? normalizeReceiptPath(receiptPath) : null

      if (localReceiptUri) {
        const uploadedReceiptPath = await uploadSelectedReceipt(expense.id)
        if (!uploadedReceiptPath) {
          setSubmitting(false)
          notificationError()
          return
        }
        nextReceiptPath = uploadedReceiptPath
      }

      // ── OCC: Server-Wins ────────────────────────────────────────────────────
      // Increment version; filter strictly on the version we just confirmed.
      const result = await supabase
        .from('expenses')
        .update({
          ...basePayload,
          receipt_image_path: nextReceiptPath,
          version: lastKnownVersionRef.current + 1,
        })
        .eq('id', expense.id)
        .eq('version', lastKnownVersionRef.current)   // ← OCC lock
        .select()

      if (result.error) {
        sbError = result.error
      } else if (!result.data || result.data.length === 0) {
        // OCC conflict: Admin App beat us between our SELECT and UPDATE.
        setSubmitting(false)
        notificationError()
        Alert.alert(
          'Update Failed',
          'This expense was modified by an administrator. The latest data will now be loaded.',
          [{ text: 'OK', onPress: onConflict }]
        )
        return
      }

      if (previousReceiptPath && previousReceiptPath !== nextReceiptPath) {
        await deleteStoredReceipt(previousReceiptPath)
      }

      setReceiptPath(nextReceiptPath)
      clearReceipt()
      // Successful push: mark clean, update ref to the version we just wrote
      setIsDirty(false)
      lastKnownVersionRef.current = lastKnownVersionRef.current + 1
    } else {
      const newExpenseId = Crypto.randomUUID()
      const result = await supabase
        .from('expenses')
        .insert({
          ...basePayload,
          id: newExpenseId,
          project_id: projectId ?? '',
          created_at: now,
          receipt_image_path: null,
        })
      sbError = result.error

      if (!sbError && localReceiptUri) {
        const uploadedReceiptPath = await uploadSelectedReceipt(newExpenseId)

        if (uploadedReceiptPath) {
          const receiptResult = await supabase
            .from('expenses')
            .update({
              receipt_image_path: uploadedReceiptPath,
              updated_at: Date.now(),
            })
            .eq('id', newExpenseId)

          if (receiptResult.error) {
            await deleteStoredReceipt(uploadedReceiptPath)
            partialWarning =
              'Expense was saved, but the receipt could not be attached. You can retry by editing the expense.'
          } else {
            setReceiptPath(uploadedReceiptPath)
            clearReceipt()
          }
        } else {
          partialWarning =
            'Expense was saved, but the receipt upload failed. You can retry by editing the expense.'
        }
      }
    }

    setSubmitting(false)

    if (sbError) {
      setError(sbError.message)
      notificationError()
    } else {
      if (partialWarning) {
        notificationWarning()
        Alert.alert('Receipt Upload Incomplete', partialWarning)
      } else {
        notificationSuccess()
      }
      setSuccess(true)
    }
  }

  const handleDelete = () => {
    if (!expense) return
    Alert.alert(
      'Delete Expense',
      'Are you sure you want to delete this expense?',
      [
        { text: 'Cancel', style: 'cancel' },
        {
          text: 'Delete',
          style: 'destructive',
          onPress: async () => {
            notificationWarning()
            try {
              await deleteExpense(expense.id)
              notificationSuccess()
              router.back()
            } catch (e: unknown) {
              notificationError()
              Alert.alert('Error', e instanceof Error ? e.message : 'Failed to delete expense.')
            }
          },
        },
      ]
    )
  }

  const handleDateConfirm = (ts: number) => {
    setDateOfExpense(new Date(ts))
    setDateError(null)
    setShowDatePicker(false)
    setIsDirty(true)
  }

  return (
    <>
      <SafeAreaView style={styles.safeArea} edges={['bottom']}>
        <KeyboardAvoidingView
          behavior={Platform.OS === 'ios' ? 'padding' : 'height'}
          style={styles.kav}
        >
          <ScrollView
            style={styles.scrollView}
            contentContainerStyle={styles.scrollContent}
            keyboardShouldPersistTaps="handled"
            showsVerticalScrollIndicator={false}
          >
            <Surface style={styles.card} elevation={1}>
              <View style={styles.amountWrapper}>
                <TextInput
                  value={amount}
                  onChangeText={(v) => { setAmount(v); setAmountError(null); setBudgetError(null); setDateError(null); setIsDirty(true) }}
                  keyboardType="decimal-pad"
                  mode="flat"
                  style={styles.amountInput}
                  placeholder="0.00"
                  placeholderTextColor="#CBD5E1"
                  textAlign="center"
                />
                {isConverting ? (
                  <Text style={styles.convertingText}>Calculating...</Text>
                ) : convertedAmount != null && currency !== 'USD' ? (
                  <Text style={styles.convertingText}>
                    ≈ {formatCurrencyUsd(convertedAmount)}
                  </Text>
                ) : null}
                {amountError && (
                  <HelperText type="error" visible>
                    {amountError}
                  </HelperText>
                )}
                {budgetError && (
                  <HelperText type="error" visible>
                    {budgetError}
                  </HelperText>
                )}
              </View>

              <ChipSelector
                label="Currency"
                options={CURRENCY_OPTIONS}
                value={currency}
                onChange={(v) => { setCurrency(v); setIsDirty(true) }}
              />

              <View style={styles.dateRow}>
                <Text style={styles.fieldLabel}>Date</Text>
                <Surface style={styles.dateSurface} elevation={0}>
                  <Text variant="bodyMedium" style={styles.dateText}>
                    {new Date(dateOfExpense).toLocaleDateString('en-US', {
                      month: 'short',
                      day: 'numeric',
                      year: 'numeric',
                    })}
                  </Text>
                  <Button
                    mode="outlined"
                    icon="calendar"
                    onPress={() => setShowDatePicker(true)}
                    compact
                    textColor="#4F46E5"
                    style={styles.dateButton}
                  >
                    Change
                  </Button>
                </Surface>
              </View>
              {dateError && (
                <HelperText type="error" visible>
                  {dateError}
                </HelperText>
              )}
            </Surface>

            <Surface style={styles.card} elevation={1}>
              <Text style={styles.cardTitle}>Category</Text>

              <ChipSelector
                label="Expense Type *"
                options={EXPENSE_TYPE_OPTIONS}
                value={expenseType}
                onChange={(v) => { setExpenseType(v); setIsDirty(true) }}
                error={typeError}
              />
              {typeError && (
                <HelperText type="error" visible>
                  Please select an expense type.
                </HelperText>
              )}

              <ChipSelector
                label="Payment Method *"
                options={PAYMENT_METHOD_OPTIONS}
                value={paymentMethod}
                onChange={(v) => { setPaymentMethod(v); setIsDirty(true) }}
                error={methodError}
              />
              {methodError && (
                <HelperText type="error" visible>
                  Please select a payment method.
                </HelperText>
              )}

              {mode === 'edit' && (
                <ChipSelector
                  label="Payment Status"
                  options={PAYMENT_STATUS_OPTIONS}
                  value={paymentStatus}
                  onChange={(v) => { setPaymentStatus(v); setIsDirty(true) }}
                />
              )}
            </Surface>

            <Surface style={styles.card} elevation={1}>
              <Text style={styles.cardTitle}>Details</Text>

              <TextInput
                value={description}
                onChangeText={(v) => { setDescription(v); setIsDirty(true) }}
                mode="outlined"
                multiline
                numberOfLines={3}
                style={[styles.input, styles.multilineInput]}
                outlineColor="#E2E8F0"
                activeOutlineColor="#4F46E5"
                left={<TextInput.Icon icon="note-text-outline" />}
                placeholder="Add a note or description..."
                placeholderTextColor="#94A3B8"
              />

              <TextInput
                value={claimant}
                mode="outlined"
                style={styles.input}
                outlineColor="#E2E8F0"
                activeOutlineColor="#4F46E5"
                left={<TextInput.Icon icon="account-outline" />}
                editable={false}
                disabled
              />
            </Surface>

            {/* ── Receipt & Location ───────────────────────────────────────── */}
            <Surface style={styles.card} elevation={1}>
              <Text style={styles.cardTitle}>Receipt & Location</Text>

              {/* Location row */}
              <View style={styles.locationRow}>
                <TextInput
                  value={resolvedLocation}
                  onChangeText={(v) => { setLocation(v); setIsDirty(true) }}
                  mode="outlined"
                  style={styles.locationInput}
                  outlineColor="#E2E8F0"
                  activeOutlineColor="#4F46E5"
                  left={<TextInput.Icon icon="map-marker-outline" />}
                  placeholder="Enter location or tap GPS"
                  placeholderTextColor="#94A3B8"
                />
                {/* GPS detect button */}
                <Pressable
                  onPress={handleDetectLocation}
                  disabled={locLoading}
                  hitSlop={12}
                  style={styles.gpsButton}
                  accessibilityLabel="Detect current location"
                >
                  {locLoading ? (
                    <ActivityIndicator size="small" color="#4F46E5" />
                  ) : (
                    <MaterialCommunityIcons name="crosshairs-gps" size={22} color="#4F46E5" />
                  )}
                </Pressable>
              </View>

              {/* Location error */}
              {locError && (
                <HelperText type="error" visible>
                  {locError}
                </HelperText>
              )}

              {/* Location helper hint */}
              {!locError && !resolvedLocation && !locLoading && (
                <HelperText type="info" visible>
                  Tap the GPS button to auto-detect your location.
                </HelperText>
              )}

              {/* Divider */}
              <View style={styles.sectionDivider} />

              {/* Receipt section */}
              <Text style={styles.fieldLabel}>Receipt Photo</Text>

              {uploadLoading || receiptPreviewLoading ? (
                <View style={styles.receiptUploading}>
                  <ActivityIndicator size="small" color="#4F46E5" />
                  <Text style={styles.receiptUploadingText}>
                    {uploadLoading ? 'Processing receipt…' : 'Loading receipt…'}
                  </Text>
                </View>
              ) : receiptDisplayUri ? (
                <ReceiptPreview
                  uri={receiptDisplayUri}
                  onClear={() => {
                    lightImpact()
                    if (localReceiptUri) {
                      clearReceipt()
                    } else {
                      setReceiptPath(null)
                      setRemoteReceiptUri(null)
                    }
                    setIsDirty(true)
                  }}
                  onRetake={() => {
                    lightImpact()
                    void pickFromCamera()
                  }}
                />
              ) : (
                <View style={styles.receiptPicker}>
                  <Pressable
                    onPress={() => {
                      lightImpact()
                      void pickFromCamera()
                    }}
                    style={styles.receiptOption}
                  >
                    <View style={styles.receiptOptionIcon}>
                      <MaterialCommunityIcons name="camera-outline" size={20} color="#4F46E5" />
                    </View>
                    <Text style={styles.receiptOptionText}>Take photo</Text>
                  </Pressable>

                  <Pressable
                    onPress={() => {
                      lightImpact()
                      void pickFromGallery()
                    }}
                    style={styles.receiptOption}
                  >
                    <View style={styles.receiptOptionIcon}>
                      <MaterialCommunityIcons name="image-outline" size={20} color="#4F46E5" />
                    </View>
                    <Text style={styles.receiptOptionText}>Choose from library</Text>
                  </Pressable>
                </View>
              )}

              {/* Upload error */}
              {uploadError && (
                <HelperText type="error" visible>
                  {uploadError}
                </HelperText>
              )}
            </Surface>

            {mode === 'edit' && (
              <Surface style={styles.deleteCard} elevation={1}>
                <Button
                  mode="outlined"
                  icon="delete-outline"
                  onPress={handleDelete}
                  textColor="#EF4444"
                  style={styles.deleteButton}
                >
                  Delete Expense
                </Button>
              </Surface>
            )}
          </ScrollView>

          <View style={styles.submitWrapper}>
            <Button
              mode="contained"
              onPress={handleSubmit}
              loading={submitting}
              // NUCLEAR FIX — disable the button when nothing changed in edit mode.
              // The isDirty guard inside handleSubmit catches any remaining edge cases,
              // but the button itself being disabled is the first line of defence.
              disabled={submitting || (mode === 'edit' && !isDirty)}
              style={styles.submitButton}
              contentStyle={styles.submitButtonContent}
              labelStyle={styles.submitButtonLabel}
            >
              {submitting
                ? 'Saving...'
                : mode === 'edit' && !isDirty
                  ? 'No changes'
                  : mode === 'edit'
                    ? 'Save Changes'
                    : 'Submit Expense'}
            </Button>
          </View>
        </KeyboardAvoidingView>
      </SafeAreaView>

      <DatePickerModal
        visible={showDatePicker}
        value={dateOfExpense.getTime()}
        onConfirm={handleDateConfirm}
        onCancel={() => setShowDatePicker(false)}
        minimumDate={projectStartDate}
        maximumDate={projectEndDate ?? undefined}
        subtitle="Choose the expense date"
      />

      <Snackbar
        visible={!!error}
        onDismiss={() => setError(null)}
        duration={4000}
        style={{ backgroundColor: '#EF4444' }}
        action={{ label: 'Dismiss', onPress: () => setError(null) }}
      >
        {error}
      </Snackbar>

      <Snackbar
        visible={success}
        onDismiss={() => {
          setSuccess(false)
          router.back()
        }}
        duration={2000}
        style={{ backgroundColor: '#10B981' }}
      >
        {mode === 'edit' ? 'Expense updated!' : 'Expense added successfully!'}
      </Snackbar>
    </>
  )
}

const styles = StyleSheet.create({
  safeArea: {
    flex: 1,
    backgroundColor: '#F8FAFC',
  },
  kav: {
    flex: 1,
    backgroundColor: '#F8FAFC',
  },
  scrollView: {
    flex: 1,
  },
  scrollContent: {
    padding: 16,
    paddingBottom: 8,
  },
  card: {
    backgroundColor: '#FFFFFF',
    borderRadius: 16,
    padding: 20,
    marginBottom: 16,
  },
  cardTitle: {
    fontSize: 15,
    fontWeight: '600',
    color: '#1E293B',
    marginBottom: 16,
  },
  amountWrapper: {
    alignItems: 'center',
    marginBottom: 20,
  },
  amountInput: {
    backgroundColor: '#F8FAFC',
    fontSize: 48,
    fontWeight: '700',
    color: '#1E293B',
    width: '100%',
  },
  convertingText: {
    fontSize: 12,
    color: '#94A3B8',
    marginTop: 4,
  },
  fieldLabel: {
    fontSize: 13,
    fontWeight: '500',
    color: '#64748B',
    marginBottom: 8,
  },
  dateRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginTop: 16,
  },
  dateSurface: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    backgroundColor: '#F8FAFC',
    borderRadius: 12,
    paddingHorizontal: 14,
    paddingVertical: 10,
    flex: 1,
    marginLeft: 12,
  },
  dateText: {
    color: '#1E293B',
    fontWeight: '500',
    fontSize: 14,
  },
  dateButton: {
    borderColor: '#E2E8F0',
    borderRadius: 8,
  },
  input: {
    backgroundColor: '#FFFFFF',
    marginBottom: 12,
  },
  multilineInput: {
    minHeight: 88,
  },
  deleteCard: {
    backgroundColor: '#FFFFFF',
    borderRadius: 16,
    padding: 20,
    marginBottom: 16,
  },
  deleteButton: {
    borderColor: '#EF4444',
    borderRadius: 12,
  },
  submitWrapper: {
    paddingHorizontal: 16,
    paddingTop: 12,
    paddingBottom: 16,
    backgroundColor: '#F8FAFC',
  },
  submitButton: {
    borderRadius: 12,
  },
  submitButtonContent: {
    height: 56,
  },
  submitButtonLabel: {
    fontSize: 16,
    fontWeight: '700',
  },
  // ── Receipt & Location styles ───────────────────────────────────────────
  locationRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
    marginBottom: 6,
  },
  locationInput: {
    flex: 1,
    backgroundColor: '#FFFFFF',
  },
  gpsButton: {
    width: 44,
    height: 44,
    borderRadius: 12,
    borderWidth: 1.5,
    borderColor: '#E2E8F0',
    alignItems: 'center',
    justifyContent: 'center',
    backgroundColor: '#FFFFFF',
  },
  sectionDivider: {
    height: 1,
    backgroundColor: '#F1F5F9',
    marginVertical: 16,
  },
  receiptUploading: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
    paddingVertical: 12,
  },
  receiptUploadingText: {
    fontSize: 13,
    color: '#64748B',
  },
  receiptPicker: {
    flexDirection: 'row',
    gap: 12,
  },
  receiptOption: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
    paddingVertical: 14,
    paddingHorizontal: 16,
    borderRadius: 12,
    borderWidth: 1.5,
    borderColor: '#E2E8F0',
    backgroundColor: '#FFFFFF',
  },
  receiptOptionIcon: {
    width: 36,
    height: 36,
    borderRadius: 8,
    backgroundColor: '#F1F5F9',
    alignItems: 'center',
    justifyContent: 'center',
  },
  receiptOptionText: {
    fontSize: 14,
    fontWeight: '500',
    color: '#1E293B',
  },
})
