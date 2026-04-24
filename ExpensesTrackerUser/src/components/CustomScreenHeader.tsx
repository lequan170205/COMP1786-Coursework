/**
 * CustomScreenHeader.tsx — Premium fintech-style screen navigation header.
 *
 * Replaces the default Expo Router native header on non-modal screens.
 * Design: white bar, subtle shadow, back chevron + centered bold title.
 *
 * Design tokens (Financial Atelier system):
 *   background:  #FFFFFF
 *   title:       #191C1E (on_surface), 18px, weight 600
 *   back icon:    #4F46E5 (primary), 44×44pt touch target
 */
import React from 'react'
import { View, Text, StyleSheet, Platform, Pressable } from 'react-native'
import MaterialCommunityIcons from '@expo/vector-icons/MaterialCommunityIcons'
import { colors } from '../theme'

interface CustomScreenHeaderProps {
  /** Screen title displayed center */
  title: string
  /** Called when the back chevron is pressed */
  onBack: () => void
}

export function CustomScreenHeader({ title, onBack }: CustomScreenHeaderProps) {
  return (
    <View style={styles.container}>
      {/* Back button — left side, 44×44pt touch target */}
      <Pressable
        onPress={onBack}
        hitSlop={12}
        style={styles.backWrapper}
        accessibilityLabel="Go back"
        accessibilityRole="button"
      >
        <MaterialCommunityIcons
          name="chevron-left"
          size={26}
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
    paddingHorizontal: 8,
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
  backWrapper: {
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