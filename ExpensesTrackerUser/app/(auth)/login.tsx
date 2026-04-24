import { useState } from 'react'
import { View, StyleSheet, Pressable } from 'react-native'
import {
  Text,
  TextInput,
  Button,
  Snackbar,
  HelperText,
} from 'react-native-paper'
import { Stack, useRouter } from 'expo-router'
import { useAuth } from '../../src/context/AuthContext'
import { AuthScreenShell } from '../../src/components/AuthScreenShell'
import {
  mediumImpact,
  notificationError,
  notificationWarning,
} from '../../src/utils/haptics'
import { colors } from '../../src/theme'

export default function LoginScreen() {
  const router = useRouter()
  const { signIn } = useAuth()

  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [showPassword, setShowPassword] = useState(false)

  const emailValid = email.length === 0 || /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)

  const handleSignIn = async () => {
    if (!email.trim() || !password.trim()) {
      setError('Please enter your email and password.')
      notificationWarning()
      return
    }

    setLoading(true)
    setError(null)
    mediumImpact()
    const { error: authError } = await signIn(email.trim(), password)
    setLoading(false)

    if (authError) {
      setError(authError)
      notificationError()
    }
  }

  return (
    <>
      <Stack.Screen options={{ title: 'Sign In' }} />
      <AuthScreenShell
        badge="User App"
        title="Expense Tracker"
        subtitle="Sign in to continue and manage your project expenses."
        footer={
          <View style={styles.linkRow}>
            <Text style={styles.linkText}>Don&apos;t have an account? </Text>
            <Pressable onPress={() => router.push('/(auth)/register')}>
              <Text style={styles.linkAction}>Register</Text>
            </Pressable>
          </View>
        }
      >
        <View style={styles.inputWrapper}>
          <Text style={styles.inputLabel}>Email address</Text>
          <TextInput
            value={email}
            onChangeText={setEmail}
            keyboardType="email-address"
            autoCapitalize="none"
            autoComplete="email"
            mode="outlined"
            style={styles.input}
            outlineColor={colors.border}
            activeOutlineColor={colors.primary}
            left={<TextInput.Icon icon="email-outline" />}
            error={!emailValid}
          />
          {!emailValid && (
            <HelperText type="error" visible>
              Please enter a valid email address.
            </HelperText>
          )}
        </View>

        <View style={styles.inputWrapper}>
          <Text style={styles.inputLabel}>Password</Text>
          <TextInput
            value={password}
            onChangeText={setPassword}
            secureTextEntry={!showPassword}
            autoCapitalize="none"
            autoComplete="password"
            mode="outlined"
            style={styles.input}
            outlineColor={colors.border}
            activeOutlineColor={colors.primary}
            left={<TextInput.Icon icon="lock-outline" />}
            right={
              <TextInput.Icon
                icon={showPassword ? 'eye-off' : 'eye'}
                onPress={() => setShowPassword(!showPassword)}
              />
            }
          />
        </View>

        <View style={styles.submitWrapper}>
          <Button
            mode="contained"
            onPress={handleSignIn}
            loading={loading}
            disabled={loading}
            style={styles.submitButton}
            contentStyle={styles.submitButtonContent}
            labelStyle={styles.submitButtonLabel}
          >
            {loading ? 'Signing in...' : 'Sign In'}
          </Button>
        </View>
      </AuthScreenShell>

      <Snackbar
        visible={!!error}
        onDismiss={() => setError(null)}
        duration={4000}
        style={{ backgroundColor: colors.error }}
        action={{ label: 'Dismiss', onPress: () => setError(null) }}
      >
        {error}
      </Snackbar>
    </>
  )
}

const styles = StyleSheet.create({
  inputWrapper: {
    marginBottom: 4,
  },
  inputLabel: {
    fontSize: 13,
    fontWeight: '500',
    color: colors.textSecondary,
    marginBottom: 8,
  },
  input: {
    backgroundColor: colors.surface,
  },
  submitWrapper: {
    marginTop: 20,
  },
  submitButton: {
    borderRadius: 12,
  },
  submitButtonContent: {
    height: 52,
  },
  submitButtonLabel: {
    fontSize: 16,
    fontWeight: '600',
  },
  linkRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    marginTop: 20,
  },
  linkText: {
    fontSize: 14,
    color: colors.textSecondary,
  },
  linkAction: {
    fontSize: 14,
    color: colors.primary,
    fontWeight: '600',
  },
})
