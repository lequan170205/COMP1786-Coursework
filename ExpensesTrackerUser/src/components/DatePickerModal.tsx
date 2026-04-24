/**
 * DatePickerModal.tsx — Platform-aware date picker.
 *
 * Android:  standalone native date picker dialog (display="default").
 *           The DateTimePicker manages its own open/close state via the `visible`
 *           prop — no Modal wrapping needed. Consistent with Admin App MaterialDatePicker.
 *
 * iOS:      custom bottom-sheet Modal with inline spinner picker.
 *           Bottom sheet styling matches ExpenseFilterModal and other Indigo Ledger sheets.
 *
 * Import order:
 *   1. react / react-native built-ins
 *   2. Third-party (datetimepicker, vector-icons)
 *   3. Internal — relative paths
 */
import { useState, useEffect, useCallback } from 'react'
import {
  Modal,
  Pressable,
  View,
  Text,
  StyleSheet,
  Platform,
  KeyboardAvoidingView,
} from 'react-native'
import DateTimePicker, {
  type DateTimePickerEvent,
} from '@react-native-community/datetimepicker'
import { MaterialCommunityIcons } from '@expo/vector-icons'
import { colors } from '../theme'
import { lightImpact } from '../utils/haptics'

interface DatePickerModalProps {
  visible:       boolean
  value:          number | null
  onConfirm:      (timestamp: number) => void
  onCancel:       () => void
  minimumDate?:    number | null
  maximumDate?:    number | null
  /** Subtitle text shown under the title (iOS bottom sheet only). */
  subtitle?:       string
}

export function DatePickerModal({
  visible,
  value,
  onConfirm,
  onCancel,
  minimumDate,
  maximumDate,
  subtitle,
}: DatePickerModalProps) {
  const [tempDate, setTempDate] = useState<Date>(() =>
    value ? new Date(value) : new Date(),
  )

  // Reset temp date whenever the modal opens or value changes
  useEffect(() => {
    if (visible) {
      setTempDate(value ? new Date(value) : new Date())
    }
  }, [visible, value])

  const handleChange = useCallback(
    (_event: DateTimePickerEvent, selected?: Date) => {
      if (selected) setTempDate(selected)
    },
    [],
  )

  const handleConfirm = useCallback(() => {
    lightImpact()
    onConfirm(tempDate.getTime())
  }, [onConfirm, tempDate])

  const handleCancel = useCallback(() => {
    lightImpact()
    onCancel()
  }, [onCancel])

  // ── Android: standalone native date picker dialog ────────────────────────────
  // display="default" renders a system dialog ABOVE the RN view hierarchy.
  // The DateTimePicker manages its own open/close state via the `visible` prop —
  // no Modal wrapping needed. On Android the picker auto-shows when mounted
  // and auto-hides when dismissed by the native controls.
  if (Platform.OS === 'android') {
    if (!visible) return null

    return (
      <DateTimePicker
        // eslint-disable-next-line @typescript-eslint/ban-ts-comment
        // @ts-ignore — visible prop supported by @react-native-community/datetimepicker v8
        visible={visible}
        value={tempDate}
        mode="date"
        display="default"
        onChange={(_event, date) => {
          if (date) {
            onConfirm(date.getTime())
          } else {
            onCancel()
          }
        }}
        minimumDate={minimumDate != null ? new Date(minimumDate) : undefined}
        maximumDate={maximumDate != null ? new Date(maximumDate) : new Date()}
      />
    )
  }

  // ── iOS: custom bottom-sheet Modal with inline spinner picker ────────────────────
  return (
    <Modal
      visible={visible}
      transparent
      animationType="slide"
      onRequestClose={onCancel}
      statusBarTranslucent
    >
      {/* Scrim — absolute-fill: covers the ENTIRE screen */}
      <Pressable
        style={iosStyles.scrim}
        onPress={onCancel}
      />

      {/* Bottom sheet — sits above the scrim */}
      <KeyboardAvoidingView
        behavior="padding"
        style={iosStyles.keyboardWrapper}
      >
        <View style={iosStyles.sheet}>
          {/* Drag handle */}
          <View style={iosStyles.handle} />

          {/* Header */}
          <View style={iosStyles.header}>
            <Text style={iosStyles.title}>Select date</Text>
            {subtitle && <Text style={iosStyles.subtitle}>{subtitle}</Text>}
          </View>

          <View style={iosStyles.divider} />

          {/* Inline spinner picker */}
          <View style={iosStyles.pickerWrapper}>
            <DateTimePicker
              value={tempDate}
              mode="date"
              display="spinner"
              onChange={handleChange}
              minimumDate={minimumDate != null ? new Date(minimumDate) : undefined}
              maximumDate={maximumDate != null ? new Date(maximumDate) : new Date()}
              textColor={colors.text}
              accentColor={colors.primary}
              style={iosStyles.picker}
            />
          </View>

          <View style={iosStyles.divider} />

          {/* Live preview */}
          <View style={iosStyles.previewRow}>
            <MaterialCommunityIcons name="calendar-check" size={16} color={colors.primary} />
            <Text style={iosStyles.previewText}>
              {tempDate.toLocaleDateString('en-US', {
                weekday: 'long',
                month: 'long',
                day: 'numeric',
                year: 'numeric',
              })}
            </Text>
          </View>

          {/* Action buttons */}
          <View style={iosStyles.actions}>
            <Pressable style={iosStyles.cancelBtn} onPress={handleCancel}>
              <Text style={iosStyles.cancelBtnText}>Cancel</Text>
            </Pressable>
            <Pressable style={iosStyles.confirmBtn} onPress={handleConfirm}>
              <Text style={iosStyles.confirmBtnText}>Confirm</Text>
            </Pressable>
          </View>

          {/* iOS home indicator spacer */}
          <View style={{ height: 16 }} />
        </View>
      </KeyboardAvoidingView>
    </Modal>
  )
}

// ─── iOS-only styles ────────────────────────────────────────────────────────────

const iosStyles = StyleSheet.create({
  // Scrim
  scrim: {
    ...StyleSheet.absoluteFillObject,
    backgroundColor: 'rgba(0,0,0,0.45)',
  },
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
  },
  handle: {
    width: 36,
    height: 5,
    borderRadius: 3,
    backgroundColor: colors.textMuted,
    alignSelf: 'center',
    marginBottom: 16,
    opacity: 0.5,
  },
  header: {
    alignItems: 'center',
    marginBottom: 12,
  },
  title: {
    fontSize: 18,
    fontWeight: '700',
    color: colors.text,
  },
  subtitle: {
    fontSize: 13,
    color: colors.textMuted,
    marginTop: 4,
  },
  divider: {
    height: 1,
    backgroundColor: colors.border,
    marginVertical: 12,
  },
  pickerWrapper: {
    alignItems: 'center',
  },
  picker: {
    width: '100%',
    height: 180,
  },
  previewRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
    paddingHorizontal: 4,
    marginBottom: 20,
  },
  previewText: {
    fontSize: 14,
    color: colors.text,
    fontWeight: '500',
  },
  actions: {
    flexDirection: 'row',
    gap: 12,
  },
  cancelBtn: {
    flex: 1,
    paddingVertical: 14,
    borderRadius: 12,
    borderWidth: 1.5,
    borderColor: colors.border,
    alignItems: 'center',
  },
  cancelBtnText: {
    fontSize: 15,
    fontWeight: '600',
    color: colors.textSecondary,
  },
  confirmBtn: {
    flex: 1,
    paddingVertical: 14,
    borderRadius: 12,
    backgroundColor: colors.primary,
    alignItems: 'center',
  },
  confirmBtnText: {
    fontSize: 15,
    fontWeight: '700',
    color: '#FFFFFF',
  },
})
