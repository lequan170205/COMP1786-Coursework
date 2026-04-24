import { useCallback, useEffect, useState, useRef } from 'react'
import { View, ActivityIndicator, Alert } from 'react-native'
import { SafeAreaView } from 'react-native-safe-area-context'
import { useLocalSearchParams, useRouter } from 'expo-router'
import { supabase } from '../../../../src/lib/supabase'
import { ExpenseForm } from '../../../../src/components/ExpenseForm'
import { CustomModalHeader } from '../../../../src/components/CustomModalHeader'
import { useExpenses } from '../../../../src/hooks/useExpenses'
import { useProjectBudget } from '../../../../src/hooks/useProjectBudget'
import { useAuth } from '../../../../src/context/AuthContext'
import type { Expense } from '../../../../src/types/expense'

export default function EditExpenseScreen() {
  const { session } = useAuth()
  const router = useRouter()
  const { expenseId } = useLocalSearchParams<{ expenseId: string }>()
  const [expense, setExpense] = useState<Expense | null>(null)
  const [loading, setLoading] = useState(true)
  const currentUserEmail = session?.user?.email?.trim().toLowerCase() ?? ''

  // FIX: Store expenseId in a ref so handleConflict always reads the current value
  // without needing to be listed as a useCallback dependency (which would recreate
  // the function every time expenseId changes mid-edit, breaking the closure).
  const expenseIdRef = useRef(expenseId)
  useEffect(() => {
    expenseIdRef.current = expenseId
  }, [expenseId])

  // FIX: Derive projectId from the LOCAL state, NOT from the prop.
  // On first render expense is null → projectId = '' (correct — useExpenses skips).
  // Once expense loads and setExpense fires, projectId updates to the real value
  // AND useExpenses receives the correct projectId on the SAME render where the
  // expense itself is available, so budget guards work immediately.
  const projectId = expense?.project_id ?? ''
  const { expenses: existingExpenses, refetch } = useExpenses(projectId)
  const { projectBudget, projectStartDate, projectEndDate } = useProjectBudget(projectId)

  useEffect(() => {
    if (!expenseId) return
    supabase
      .from('expenses')
      .select('*')
      .eq('id', expenseId)
      .single()
      .then(({ data }) => {
        if (data) {
          const nextExpense = data as Expense
          if (
            currentUserEmail &&
            nextExpense.claimant?.trim().toLowerCase() !== currentUserEmail
          ) {
            Alert.alert('Read-only expense', 'You can only edit expenses you submitted.', [
              { text: 'OK', onPress: () => router.back() },
            ])
          } else {
            setExpense(nextExpense)
          }
        }
        setLoading(false)
      })
  }, [currentUserEmail, expenseId, router])

  // FIX: Always use the ref so we read the latest expenseId even if the
  // useCallback was memoised with a stale value in its dependency array.
  // Also re-fetch the full list AND the single row so form local state can
  // be patched by ExpenseForm's onConflict handler.
  const handleConflict = useCallback(async () => {
    await refetch()
    const id = expenseIdRef.current
    if (id) {
      const { data } = await supabase
        .from('expenses')
        .select('*')
        .eq('id', id)
        .single()
      if (data) setExpense(data as Expense)
    }
  }, [refetch]) // no expenseId dependency — reads from ref instead

  if (loading) {
    return (
      <View style={{ flex: 1, justifyContent: 'center', alignItems: 'center' }}>
        <ActivityIndicator size="large" />
      </View>
    )
  }

  if (!expense) {
    return (
      <View style={{ flex: 1, justifyContent: 'center', alignItems: 'center' }}>
        <ActivityIndicator size="small" />
      </View>
    )
  }

  return (
    <SafeAreaView style={{ flex: 1 }} edges={['top', 'bottom']}>
      <CustomModalHeader title="Edit Expense" onClose={() => router.back()} />
      <ExpenseForm
        mode="edit"
        expense={expense}
        projectBudget={projectBudget}
        existingExpenses={existingExpenses}
        projectStartDate={projectStartDate}
        projectEndDate={projectEndDate}
        onConflict={handleConflict}
      />
    </SafeAreaView>
  )
}
