/**
 * useLocation.ts — GPS location detection hook.
 *
 * Uses expo-location (SDK 55) to:
 * 1. Request foreground location permission
 * 2. Get current GPS coordinates
 * 3. Reverse geocode coordinates → human-readable location string
 *
 * The location string and lat/lng are suitable for storing directly in
 * Expense.location / Expense.latitude / Expense.longitude.
 *
 * Prerequisites:
 * - Add "NSLocationWhenInUseUsageDescription" to ios.infoPlist (via app.json)
 * - Run `npx expo prebuild` after adding permissions
 */

import { useState, useCallback } from 'react'
import * as Location from 'expo-location'

export interface UseLocationResult {
  /** Human-readable location string, e.g. "123 Main St, London, UK" */
  location: string | null
  /** GPS latitude in decimal degrees, or null if not detected */
  latitude: number | null
  /** GPS longitude in decimal degrees, or null if not detected */
  longitude: number | null
  /** True while requesting permission or fetching coordinates */
  loading: boolean
  /** Error message if permission denied or GPS failed */
  error: string | null
  /** Trigger location detection (permission + GPS + reverse geocode) */
  detect: () => Promise<void>
  /** Clear all location fields */
  clear: () => void
}

export function useLocation(): UseLocationResult {
  const [location, setLocation]       = useState<string | null>(null)
  const [latitude, setLatitude]       = useState<number | null>(null)
  const [longitude, setLongitude]     = useState<number | null>(null)
  const [loading, setLoading]         = useState(false)
  const [error, setError]             = useState<string | null>(null)

  const clear = useCallback(() => {
    setLocation(null)
    setLatitude(null)
    setLongitude(null)
    setError(null)
    setLoading(false)
  }, [])

  const detect = useCallback(async () => {
    setLoading(true)
    setError(null)

    // ── Step 1: Request foreground permission ────────────────────────────────
    const { status } = await Location.requestForegroundPermissionsAsync()
    if (status !== 'granted') {
      setError('Location permission denied. Enable it in Settings to auto-detect.')
      setLoading(false)
      return
    }

    // ── Step 2: Get current GPS position ────────────────────────────────────
    let coords: Location.LocationObjectCoords
    try {
      const position = await Location.getCurrentPositionAsync({
        accuracy: Location.Accuracy.Balanced,
      })
      coords = position.coords
    } catch (e) {
      const err = e as { code?: string; message?: string }

      // Specific error messages per failure type
      if (err.code === 'POSITION_UNAVAILABLE') {
        // Simulator or device with GPS disabled
        setError('Location unavailable. On iOS Simulator: enable GPS via Features → Location → Freeway Drive, or use a physical device.')
      } else if (err.code === 'TIMEOUT') {
        setError('Location request timed out. Please try again.')
      } else {
        // Permission or unknown error
        setError('Could not get your location. Please try again.')
      }
      setLoading(false)
      return
    }

    setLatitude(coords.latitude)
    setLongitude(coords.longitude)

    // ── Step 3: Reverse geocode → human-readable name ─────────────────────────
    try {
      const [address] = await Location.reverseGeocodeAsync({
        latitude: coords.latitude,
        longitude: coords.longitude,
      })

      if (address) {
        const parts: string[] = []
        if (address.street)       parts.push(address.street)
        if (address.city)         parts.push(address.city)
        if (address.region)       parts.push(address.region)
        if (address.country)      parts.push(address.country)
        const locationString = parts.length > 0 ? parts.join(', ') : null
        setLocation(locationString)
      }
    } catch {
      // Reverse geocode failure is non-fatal — coordinates are already captured
      setLocation(null)
    }

    setLoading(false)
  }, [])

  return { location, latitude, longitude, loading, error, detect, clear }
}
