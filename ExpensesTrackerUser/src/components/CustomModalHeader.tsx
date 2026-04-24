/**
 * CustomModalHeader.tsx — Premium fintech-style modal navigation header.
 *
 * Design: Clean white bar, centered bold title, sleek close button.
 * Used by add-expense and edit-expense modal screens.
 *
 * Design tokens (Financial Atelier system):
 *   background:  #FFFFFF
 *   border:       #E2E8F0
 *   title:        #191C1E (on_surface), 18px, weight 600
 *   close icon:   #4F46E5 (primary), 44×44pt touch target
 */
import React from 'react'
import { View, Text, StyleSheet, Platform, Pressable } from 'react-native'
import MaterialCommunityIcons from '@expo/vector-icons/MaterialCommunityIcons'
import { colors } from '../theme'

interface CustomModalHeaderProps {
  title: string
  onClose: () => void
}

export function CustomModalHeader({ title, onClose }: CustomModalHeaderProps) {
  return (
    <View style={styles.container}>
      {/* Close button — left side, 44×44pt touch target */}
      <Pressable
        onPress={onClose}
        hitSlop={12}
        style={styles.closeWrapper}
        accessibilityLabel="Close"
        accessibilityRole="button"
      >
        <MaterialCommunityIcons
          name="close"
          size={22}
          color={colors.primary}
        />
      </Pressable>

      {/* Title — centered */}
      <Text style={styles.title} numberOfLines={1}>
        {title}
      </Text>

      {/* Right side — mirrored empty space to keep title optically centred */}
      <View style={styles.rightSpacer} />
    </View>
  )
}

const styles = StyleSheet.create({
  container: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    backgroundColor: '#FFFFFF',
    paddingBottom: 12,
    paddingTop: 14,
    paddingHorizontal: 16,
    ...Platform.select({
      ios: {
        shadowColor: '#000',
        shadowOffset: { width: 0, height: 2 },
        shadowOpacity: 0.08,
        shadowRadius: 6,
      },
      android: {
        elevation: 4,
      },
    }),
  },
  // Wraps the Pressable — ensures the 44×44pt touch area is preserved
  closeWrapper: {
    width: 44,
    height: 44,
    justifyContent: 'center',
    alignItems: 'center',
  },
  title: {
    flex: 1,
    textAlign: 'center',
    fontSize: 18,
    fontWeight: '600',
    color: colors.onSurface,
    letterSpacing: -0.2,
  },
  rightSpacer: {
    width: 44,
  },
})
