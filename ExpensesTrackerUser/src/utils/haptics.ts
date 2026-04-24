/**
 * Centralized haptics utility with graceful fallback.
 * All haptics calls in the app must go through this module.
 * Native module unavailability (e.g., some iOS simulators, web) is caught and
 * logged once per session — the app continues without crashing.
 */

import * as Haptics from 'expo-haptics'
import { Platform } from 'react-native'

// Track which calls have already warned to avoid log spam on repeated taps.
const _warned = new Set<string>()

function warnOnce(key: string, message: string): void {
  if (!_warned.has(key)) {
    _warned.add(key)
    console.warn(`[haptics] ${message}`)
  }
}

function isAvailable(): boolean {
  // Haptics are not supported on web
  if (Platform.OS === 'web') return false
  return true
}

// ── Impact ────────────────────────────────────────────────────────────────────

export function lightImpact(): void {
  if (!isAvailable()) return
  try {
    Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Light)
  } catch {
    warnOnce('lightImpact', 'Haptics unavailable — falling back silently.')
  }
}

export function mediumImpact(): void {
  if (!isAvailable()) return
  try {
    Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Medium)
  } catch {
    warnOnce('mediumImpact', 'Haptics unavailable — falling back silently.')
  }
}

export function heavyImpact(): void {
  if (!isAvailable()) return
  try {
    Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Heavy)
  } catch {
    warnOnce('heavyImpact', 'Haptics unavailable — falling back silently.')
  }
}

// ── Notification ────────────────────────────────────────────────────────────────

export function notificationSuccess(): void {
  if (!isAvailable()) return
  try {
    Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success)
  } catch {
    warnOnce('notificationSuccess', 'Haptics unavailable — falling back silently.')
  }
}

export function notificationWarning(): void {
  if (!isAvailable()) return
  try {
    Haptics.notificationAsync(Haptics.NotificationFeedbackType.Warning)
  } catch {
    warnOnce('notificationWarning', 'Haptics unavailable — falling back silently.')
  }
}

export function notificationError(): void {
  if (!isAvailable()) return
  try {
    Haptics.notificationAsync(Haptics.NotificationFeedbackType.Error)
  } catch {
    warnOnce('notificationError', 'Haptics unavailable — falling back silently.')
  }
}
