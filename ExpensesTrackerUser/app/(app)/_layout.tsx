import { useEffect } from 'react'
import { Stack, useRouter } from 'expo-router'
import { useAuth } from '../../src/context/AuthContext'

export default function AppLayout() {
  const router = useRouter()
  const { session, loading } = useAuth()

  // If session is cleared (e.g., token expired), redirect to login
  useEffect(() => {
    if (!loading && session === null) {
      router.replace('/(auth)/login')
    }
  }, [loading, session, router])

  return (
    <Stack screenOptions={{ headerShown: false }}>
      <Stack.Screen name="index" />
    </Stack>
  )
}
