'use client'

import {
  createContext,
  useContext,
  useEffect,
  useState,
  type ReactNode,
} from 'react'
import type { Session } from '@supabase/supabase-js'
import { supabase } from '../lib/supabase'

interface AuthContextValue {
  session: Session | null
  loading: boolean
  signIn: (email: string, password: string) => Promise<{ error: string | null }>
  signUp: (email: string, password: string) => Promise<{ error: string | null }>
  signOut: () => Promise<void>
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(null)
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    let isMounted = true

    const initializeAuth = async () => {
      try {
        // Restore session — Supabase reads from SecureStore via the adapter in supabase.ts
        const { data } = await supabase.auth.getSession()
        if (isMounted) {
          setSession(data.session)
        }
      } finally {
        if (isMounted) {
          setLoading(false)
        }
      }
    }

    void initializeAuth()

    // Sync React state on auth changes. Supabase handles storage internally.
    const { data } = supabase.auth.onAuthStateChange((_event, session) => {
      if (isMounted) {
        setSession(session)
      }
    })

    return () => {
      isMounted = false
      data.subscription.unsubscribe()
    }
  }, [])

  const signIn = async (email: string, password: string) => {
    const { error } = await supabase.auth.signInWithPassword({ email, password })
    return { error: error ? friendlyError(error.message) : null }
  }

  const signUp = async (email: string, password: string) => {
    const { error } = await supabase.auth.signUp({ email, password })
    return { error: error ? friendlyError(error.message) : null }
  }

  const signOut = async () => {
    await supabase.auth.signOut()
  }

  return (
    <AuthContext.Provider
      value={{ session, loading, signIn, signUp, signOut }}
    >
      {children}
    </AuthContext.Provider>
  )
}

// ─── Helpers ────────────────────────────────────────────────────────────────

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside <AuthProvider>')
  return ctx
}

/** Map raw Supabase error messages to user-friendly strings. */
export function friendlyError(message: string): string {
  const lower = message.toLowerCase()
  if (lower.includes('invalid login credentials'))
    return 'Incorrect email or password. Please try again.'
  if (lower.includes('user already registered'))
    return 'An account with this email already exists.'
  if (lower.includes('email signups are disabled') || lower.includes('email logins are disabled'))
    return 'Email/password sign-in is currently disabled in Supabase. Please enable the Email provider in Auth settings.'
  if (lower.includes('email rate limit exceeded') || lower.includes('over_email_send_rate_limit'))
    return 'Supabase signup emails are currently rate-limited. Please try again later or check your Auth email settings.'
  if (lower.includes('invalid email'))
    return 'Please enter a valid email address.'
  if (lower.includes('password should be at least') || lower.includes('password must be at least'))
    return 'Password must be at least 6 characters.'
  if (lower.includes('network'))
    return 'Network error. Please check your internet connection.'
  if (lower.includes('too many requests'))
    return 'Too many attempts. Please try again later.'
  return 'Something went wrong. Please try again.'
}
