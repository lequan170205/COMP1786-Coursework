/**
 * BudgetProgressBar.tsx — Dumb UI component.
 *
 * STITCH → CODE TRANSLATION MAP
 * ─────────────────────────────
 * Track:       h-2 (8pt), bg-surface-container-low (#f2f4f6), rounded-full
 * Fill:        h-2 (8pt), rounded-full
 * Fill color:  < 70% → success (#10B981) | 70-90% → warning (#F59E0B) | > 90% → error (#EF4444)
 * Label row:   spent/budget (12px, color outline (#777587) | pct badge (12px bold, fill color)
 *
 * Layout: flex-col, gap-2 (8pt between track and label row).
 */
import React from 'react'
import { View } from 'react-native'
import { Text } from 'react-native-paper'
import { colors } from '../theme'
import { formatCurrencyUsd } from '../utils/financeUtils'

interface BudgetProgressBarProps {
  budget: number
  spent: number
}

function fillColor(pct: number): string {
  if (pct >= 90) return colors.error
  if (pct >= 70) return colors.warning
  return colors.success
}

export function BudgetProgressBar({ budget, spent }: BudgetProgressBarProps) {
  const pct = budget > 0 ? Math.min(Math.round((spent / budget) * 100), 100) : 0
  const fc = fillColor(pct)

  return (
    <View className="flex-col gap-2">
      {/* Track — overflow-hidden clips the fill to h-2 */}
      <View
        className="h-2 rounded-full overflow-hidden"
        style={{ backgroundColor: colors.surfaceContainerLow }}>
        {/* Fill — width is computed, so inline style is unavoidable */}
        <View
          className="h-2 rounded-full"
          style={{ width: `${pct}%`, backgroundColor: fc }}
        />
      </View>

      {/* Label row */}
      <View className="flex-row items-center justify-between">
        <Text style={{ fontSize: 12, color: colors.outline }}>
          {formatCurrencyUsd(spent)} of {formatCurrencyUsd(budget)}
        </Text>
        <Text style={{ fontSize: 12, fontWeight: '700', color: fc }}>
          {pct}%
        </Text>
      </View>
    </View>
  )
}
