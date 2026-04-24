/**
 * SkeletonCard.tsx — Premium shimmer skeleton for project list loading.
 *
 * Visual spec (Indigo Ledger "Financial Atelier"):
 *   Card:     bg #ffffff (surfaceLowest), rounded-2xl, p-4, gap-10 (10pt)
 *   Shimmer:  Animated sweep surfaceContainerLow → surfaceContainerHigh → surfaceContainerLow
 *   Elements: circle 40px | name lines | progress bar | amount shapes
 *
 * Animation: uses react-native built-in Animated (no Reanimated dependency).
 */
import React, { useEffect, useRef } from 'react'
import { View, Animated, Easing } from 'react-native'
import { ilColors } from '../theme/indigoLedger'

// ─── Design tokens ──────────────────────────────────────────────────────────────
const SHIMMER_BASE     = ilColors.surfaceContainerLow  // #f2f4f6
const SHIMMER_OVERLAY  = ilColors.surfaceContainerHigh // #e6e8ea

// ─── ShimmerLine ──────────────────────────────────────────────────────────────

interface ShimmerLineProps {
  width?: number
  height?: number
  roundedFull?: boolean
}

function ShimmerLine({ width = 100, height = 12, roundedFull = false }: ShimmerLineProps) {
  const anim = useRef(new Animated.Value(0)).current

  useEffect(() => {
    const loop = Animated.loop(
      Animated.timing(anim, {
        toValue: 1,
        duration: 1400,
        easing: Easing.linear,
        useNativeDriver: true,
      })
    )
    loop.start()
    return () => loop.stop()
  }, [anim])

  const translateX = anim.interpolate({
    inputRange: [0, 1],
    outputRange: [-width * 1.2, width * 1.2],
  })

  return (
    <View
      className="overflow-hidden"
      style={{ width, height, borderRadius: roundedFull ? height / 2 : 6 }}
    >
      <View className="absolute inset-0" style={{ backgroundColor: SHIMMER_BASE }} />
      <Animated.View
        className="absolute inset-0 opacity-80"
        style={[
          { backgroundColor: SHIMMER_OVERLAY },
          { transform: [{ translateX }, { skewX: '-20deg' }] },
          { width: width * 0.6 },
        ]}
      />
    </View>
  )
}

// ─── SkeletonCard ─────────────────────────────────────────────────────────────

/**
 * Exactly mirrors ProjectCard layout:
 *   p-4 (16pt), gap-10 (10pt), IconCircle 40×40,
 *   h-2 progress bar, amount badge shapes, status pill shape.
 */
export function SkeletonCard() {
  return (
    <View
      className="bg-surface-lowest rounded-2xl p-4"
      style={{ gap: 10, elevation: 1 }}
    >
      {/* Row 1: icon + name block + heart placeholder */}
      <View className="flex-row items-center gap-3">
        <ShimmerLine width={40} height={40} roundedFull />
        <View className="flex-1" style={{ gap: 6 }}>
          <ShimmerLine width={60} height={10} />
          <ShimmerLine width={160} height={14} />
        </View>
        <ShimmerLine width={44} height={44} roundedFull />
      </View>

      {/* Row 2: manager + date caption */}
      <View className="flex-row items-center gap-1">
        <ShimmerLine width={14} height={12} />
        <ShimmerLine width={80} height={12} />
        <ShimmerLine width={14} height={12} />
        <ShimmerLine width={100} height={12} />
      </View>

      {/* Row 3: progress bar */}
      <View className="flex-row items-center gap-3">
        <View className="flex-1 h-2 rounded-full overflow-hidden" style={{ backgroundColor: SHIMMER_BASE }}>
          <ShimmerLine width={999} height={8} />
        </View>
        <ShimmerLine width={32} height={12} />
      </View>

      {/* Row 4: amount badges + status pill */}
      <View className="flex-row items-center justify-between">
        <View className="flex-row items-center gap-2">
          <ShimmerLine width={70} height={22} roundedFull />
          <ShimmerLine width={10} height={12} />
          <ShimmerLine width={70} height={22} roundedFull />
        </View>
        <ShimmerLine width={70} height={22} roundedFull />
      </View>
    </View>
  )
}

// ─── SkeletonList ────────────────────────────────────────────────────────────

/**
 * Renders N skeleton cards with 10pt gap (matching ItemSeparator).
 */
export function SkeletonList({ count = 3 }: { count?: number }) {
  return (
    <View className="px-4">
      {Array.from({ length: count }).map((_, i) => (
        <View key={i} className="mb-2.5">
          <SkeletonCard />
        </View>
      ))}
    </View>
  )
}
