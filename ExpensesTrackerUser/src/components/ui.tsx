/**
 * ui.tsx — Shared dumb UI components.
 * Design tokens: Indigo Ledger "Financial Atelier" palette.
 */
import React from 'react'
import { View, Pressable, Image } from 'react-native'
import { Text } from 'react-native-paper'
import MaterialCommunityIcons from '@expo/vector-icons/MaterialCommunityIcons'
import { colors } from '../theme'

// ─── IconCircle ────────────────────────────────────────────────────────────────

interface IconCircleProps {
  icon: string
  color?: string
  size?: number
}

/**
 * Renders an icon inside a coloured circular background.
 * Background: color at ~6% opacity (hex alpha '18').
 * Icon: size × 0.5.
 */
export function IconCircle({ icon, color = colors.indigo, size = 40 }: IconCircleProps) {
  return (
    <View
      style={{ width: size, height: size, backgroundColor: color + '18' }}
      className="rounded-full items-center justify-center shrink-0"
    >
      <MaterialCommunityIcons
        name={icon as any}
        size={size * 0.5}
        color={color}
      />
    </View>
  )
}

// ─── AmountBadge ──────────────────────────────────────────────────────────────

interface AmountBadgeProps {
  amount: number
  currency?: string
  size?: 'sm' | 'lg'
}

/**
 * Pill displaying a currency amount.
 * sm:  bg-surface-container-low, text 14px bold, color onSurface
 * lg:  bg-indigo at 6% opacity,  text 20px bold,  color indigo
 */
export function AmountBadge({ amount, currency = '$', size = 'sm' }: AmountBadgeProps) {
  const isSm = size === 'sm'
  return (
    <View
      className={isSm ? 'rounded px-2 py-0.5' : 'rounded-lg px-3 py-1'}
      style={{
        backgroundColor: isSm ? colors.surfaceContainerLow : colors.indigo + '18',
      }}
    >
      <Text
        style={{
          fontSize: isSm ? 14 : 20,
          fontWeight: '700',
          color: isSm ? colors.onSurface : colors.indigo,
        }}
      >
        {currency}
        {amount.toLocaleString('en-EU', { minimumFractionDigits: 2 })}
      </Text>
    </View>
  )
}

// ─── StatusPill ──────────────────────────────────────────────────────────────

interface StatusPillProps {
  label: string
  textColor: string
  bgColor: string
}

/**
 * Small coloured chip for status labels.
 * bgColor and textColor are always derived from projectStatusColors.
 */
export function StatusPill({ label, textColor, bgColor }: StatusPillProps) {
  return (
    <View className="rounded-full px-2 py-0.5" style={{ backgroundColor: bgColor }}>
      <Text className="text-[12px] font-semibold capitalize" style={{ color: textColor }}>
        {label}
      </Text>
    </View>
  )
}

// ─── EmptyState ──────────────────────────────────────────────────────────────

interface EmptyStateProps {
  icon: string
  title: string
  subtitle?: string
  isFiltered?: boolean
}

/**
 * Indigo Ledger "Financial Atelier" empty state.
 * Icon circle: 96x96, bg-surface-container-low
 * Icon: 48px, color outline-variant
 * Title: 20px bold, color onSurface
 * Subtitle: 14px, color outline, centered, maxWidth 280
 */
export function EmptyState({ icon, title, subtitle, isFiltered = false }: EmptyStateProps) {
  return (
    <View className="flex-1 flex-col items-center justify-center py-16">
      {/* Large icon circle */}
      <View
        className="rounded-full items-center justify-center mb-5"
        style={{ width: 96, height: 96, backgroundColor: colors.surfaceContainerLow }}
      >
        <MaterialCommunityIcons
          name={icon as any}
          size={48}
          color={colors.outlineVariant}
        />
      </View>

      {/* Title — 20px bold, onSurface */}
      <Text
        className="font-bold text-center mb-2"
        style={{ fontSize: 20, color: colors.onSurface }}
      >
        {title}
      </Text>

      {/* Subtitle — 14px, outline, centered */}
      {subtitle && (
        <Text
          className="text-center"
          style={{
            fontSize: 14,
            color: colors.outline,
            lineHeight: 20,
            maxWidth: 280,
          }}
        >
          {subtitle}
        </Text>
      )}
    </View>
  )
}

// ─── ReceiptPreview ─────────────────────────────────────────────────────────────

interface ReceiptPreviewProps {
  uri: string
  onClear: () => void
  onRetake: () => void
}

/**
 * Shows a receipt thumbnail with a remove button (top-right X) and a
 * "Change photo" tap-to-retake row beneath it.
 */
export function ReceiptPreview({ uri, onClear, onRetake }: ReceiptPreviewProps) {
  return (
    <View className="flex-col items-start gap-2">
      {/* Thumbnail + remove overlay */}
      <View className="relative">
        <View
          className="rounded-lg overflow-hidden"
          style={{ width: 88, height: 88 }}
        >
          <Image
            source={{ uri }}
            style={{ width: 88, height: 88, borderRadius: 8 }}
            resizeMode="cover"
          />
        </View>

        {/* Remove button — top-right corner, 28×28 touch target */}
        <Pressable
          onPress={onClear}
          hitSlop={8}
          className="absolute -top-1.5 -right-1.5 w-7 h-7 rounded-full items-center justify-center"
          style={{ backgroundColor: colors.error }}
        >
          <MaterialCommunityIcons name="close" size={13} color="#fff" />
        </Pressable>
      </View>

      {/* Change photo */}
      <Pressable onPress={onRetake}>
        <Text style={{ fontSize: 12, color: colors.primary, fontWeight: '500' }}>
          Change photo
        </Text>
      </Pressable>
    </View>
  )
}

// ─── SectionHeader ───────────────────────────────────────────────────────────

interface SectionHeaderProps {
  title: string
}

export function SectionHeader({ title }: SectionHeaderProps) {
  return (
    <View className="px-4 mb-2 mt-2">
      <Text
        className="text-[12px] font-semibold uppercase tracking-wide"
        style={{ color: colors.onSurfaceVariant }}
      >
        {title}
      </Text>
    </View>
  )
}

// ─── Card ───────────────────────────────────────────────────────────────────

interface CardProps {
  children: React.ReactNode
  style?: object
}

export function Card({ children, style }: CardProps) {
  return (
    <View
      className="rounded-xl p-4"
      style={[{ backgroundColor: colors.surfaceLowest }, style]}
    >
      {children}
    </View>
  )
}
