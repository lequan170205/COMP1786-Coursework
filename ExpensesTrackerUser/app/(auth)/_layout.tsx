import { useEffect } from 'react'
import { Stack, useRouter } from 'expo-router'
import { useAuth } from '../../src/context/AuthContext'

export default function AuthLayout() {
  const router = useRouter()
  const { session, loading } = useAuth()

  // If user is already logged in, redirect straight to the app
  useEffect(() => {
    if (!loading && session) {
      router.replace('/(app)')
    }
  }, [loading, session, router])

  return (
    <Stack screenOptions={{ headerShown: false }}>
      <Stack.Screen name="login" />
      <Stack.Screen name="register" />
    </Stack>
  )
}
