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
  lightImpact,
  mediumImpact,
  notificationError,
  notificationWarning,
} from '../../src/utils/haptics'
import { colors } from '../../src/theme'

export default function RegisterScreen() {
  const router = useRouter()
  const { signUp } = useAuth()

  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [showPassword, setShowPassword] = useState(false)

  const emailValid = email.length === 0 || /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)
  const passwordValid = password.length === 0 || password.length >= 6
  const passwordsMatch = confirmPassword.length === 0 || password === confirmPassword

  const handleRegister = async () => {
    if (!email.trim()) {
      setError('Please enter your email address.')
      notificationWarning()
      return
    }
    if (!password) {
      setError('Please enter a password.')
      notificationWarning()
      return
    }
    if (!confirmPassword) {
      setError('Please confirm your password.')
      notificationWarning()
      return
    }
    if (password !== confirmPassword) {
      setError('Passwords do not match.')
      notificationWarning()
      return
    }

    setLoading(true)
    setError(null)
    mediumImpact()
    const { error: authError } = await signUp(email.trim(), password)
    setLoading(false)

    if (authError) {
      setError(authError)
      notificationError()
      return
    }

    router.replace('/(app)')
  }

  return (
    <>
      <Stack.Screen options={{ title: 'Create Account' }} />
      <AuthScreenShell
        badge="User App"
        title="Create Account"
        subtitle="Set up your user account and start tracking project expenses."
        footer={
          <View style={styles.linkRow}>
            <Text style={styles.linkText}>Already have an account? </Text>
            <Pressable onPress={() => router.back()}>
              <Text style={styles.linkAction}>Sign In</Text>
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
            autoComplete="new-password"
            mode="outlined"
            style={styles.input}
            outlineColor={colors.border}
            activeOutlineColor={colors.primary}
            left={<TextInput.Icon icon="lock-outline" />}
            right={
              <TextInput.Icon
                icon={showPassword ? 'eye-off' : 'eye'}
                onPress={() => {
                  lightImpact()
                  setShowPassword(!showPassword)
                }}
              />
            }
            error={!passwordValid}
          />
          {!passwordValid && (
            <HelperText type="error" visible>
              Password must be at least 6 characters.
            </HelperText>
          )}
        </View>

        <View style={styles.inputWrapper}>
          <Text style={styles.inputLabel}>Confirm password</Text>
          <TextInput
            value={confirmPassword}
            onChangeText={setConfirmPassword}
            secureTextEntry={!showPassword}
            autoCapitalize="none"
            autoComplete="new-password"
            mode="outlined"
            style={styles.input}
            outlineColor={colors.border}
            activeOutlineColor={colors.primary}
            left={<TextInput.Icon icon="lock-check-outline" />}
            error={!passwordsMatch}
          />
          {!passwordsMatch && (
            <HelperText type="error" visible>
              Passwords do not match.
            </HelperText>
          )}
        </View>

        <View style={styles.submitWrapper}>
          <Button
            mode="contained"
            onPress={handleRegister}
            loading={loading}
            disabled={loading}
            style={styles.submitButton}
            contentStyle={styles.submitButtonContent}
            labelStyle={styles.submitButtonLabel}
          >
            {loading ? 'Creating account...' : 'Create Account'}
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
