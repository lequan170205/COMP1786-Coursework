import '../global.css'

import { Stack } from 'expo-router'
import { StatusBar } from 'expo-status-bar'
import { PaperProvider, MD3LightTheme } from 'react-native-paper'
import { SafeAreaProvider } from 'react-native-safe-area-context'
import { AuthProvider } from '../src/context/AuthContext'
import { colors } from '../src/theme'

const paperTheme = {
  ...MD3LightTheme,
  colors: {
    ...MD3LightTheme.colors,
    primary:           colors.primary,
    primaryContainer:  colors.primaryLight,
    secondary:         colors.primaryLight,
    background:        colors.background,
    surface:           colors.surface,
    surfaceVariant:    colors.surfaceVariant,
    onSurface:         colors.text,
    onSurfaceVariant:  colors.textSecondary,
    outline:           colors.border,
    error:             colors.error,
  },
  roundness: 12,
}

export default function RootLayout() {
  return (
    <SafeAreaProvider>
      <AuthProvider>
        <PaperProvider theme={paperTheme}>
          <StatusBar style="auto" />
          {/*
            Both route groups are declared statically — redirects based on
            auth state are handled inside (auth)/_layout.tsx and (app)/_layout.tsx.
          */}
          <Stack screenOptions={{ headerShown: false }}>
            <Stack.Screen name="(auth)" />
            <Stack.Screen name="(app)" />
          </Stack>
        </PaperProvider>
      </AuthProvider>
    </SafeAreaProvider>
  )
}
