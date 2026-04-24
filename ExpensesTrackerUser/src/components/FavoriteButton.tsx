/**
 * FavoriteButton.tsx — Heart toggle with spring animation.
 *
 * Indigo Ledger spec:
 *   Filled heart:  color indigo (#3525cd)
 *   Outline heart: color outline (#777587)
 *
 * 44×44 touch target, spring scale animation, optimistic UI.
 */
import React, { useState, useCallback, useRef, useEffect } from 'react'
import { Pressable, Animated, StyleSheet, ViewStyle } from 'react-native'
import { MaterialCommunityIcons } from '@expo/vector-icons'
import { colors } from '../theme'
import { lightImpact } from '../utils/haptics'

// ─── Props ─────────────────────────────────────────────────────────────────────

interface FavoriteButtonProps {
  projectId: string
  isFavorite: boolean
  onToggle: (newState: boolean, projectId: string) => void
  style?: ViewStyle
}

// ─── Component ─────────────────────────────────────────────────────────────────

export function FavoriteButton({
  projectId,
  isFavorite,
  onToggle,
  style,
}: FavoriteButtonProps) {
  const [internalFavorite, setInternalFavorite] = useState(isFavorite)
  const scaleAnim = useRef(new Animated.Value(1)).current

  // Sync local state when external prop changes (e.g. after failed mutation)
  useEffect(() => {
    setInternalFavorite(isFavorite)
  }, [isFavorite])

  // ── Spring helpers ────────────────────────────────────────────────────────

  const runSpringSequence = useCallback(
    (points: number[]) => {
      const springConfig = { tension: 200, friction: 10, useNativeDriver: true }
      const animations = points.map((toValue) =>
        Animated.spring(scaleAnim, { ...springConfig, toValue })
      )
      Animated.sequence(animations).start()
    },
    [scaleAnim]
  )

  // ── Interaction handler ───────────────────────────────────────────────────

  const handlePress = useCallback(() => {
    const nextState = !internalFavorite

    lightImpact()

    if (nextState) {
      // Favouriting: full pop sequence
      runSpringSequence([0.8, 1.2, 1.0])
    } else {
      // Un-favouriting: softer tuck sequence
      runSpringSequence([0.85, 1.0])
    }

    setInternalFavorite(nextState)
    onToggle(nextState, projectId)
  }, [internalFavorite, runSpringSequence, onToggle, projectId])

  // ── Render ────────────────────────────────────────────────────────────────

  return (
    <Pressable
      onPress={handlePress}
      hitSlop={12}
      style={[styles.container, style]}
      accessibilityRole="button"
      accessibilityLabel={internalFavorite ? 'Remove from favourites' : 'Add to favourites'}
      accessibilityState={{ selected: internalFavorite }}
    >
      <Animated.View style={{ transform: [{ scale: scaleAnim }] }}>
        <MaterialCommunityIcons
          name={internalFavorite ? 'heart' : 'heart-outline'}
          size={24}
          // Indigo Ledger: filled indigo, outline muted
          color={internalFavorite ? colors.indigo : colors.outline}
        />
      </Animated.View>
    </Pressable>
  )
}

// ─── Styles ───────────────────────────────────────────────────────────────────

const styles = StyleSheet.create({
  container: {
    width: 44,
    height: 44,
    borderRadius: 22,
    justifyContent: 'center',
    alignItems: 'center',
    backgroundColor: 'transparent',
  },
})
