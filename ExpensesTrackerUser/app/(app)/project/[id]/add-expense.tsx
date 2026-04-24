import { useLocalSearchParams, useRouter } from 'expo-router'
import { SafeAreaView } from 'react-native-safe-area-context'
import { ExpenseForm } from '../../../../src/components/ExpenseForm'
import { CustomModalHeader } from '../../../../src/components/CustomModalHeader'
import { useExpenses } from '../../../../src/hooks/useExpenses'
import { useProjectBudget } from '../../../../src/hooks/useProjectBudget'

export default function AddExpenseScreen() {
  const router = useRouter()
  const { id: projectId } = useLocalSearchParams<{ id: string }>()
  const { expenses: existingExpenses } = useExpenses(projectId ?? '')
  const { projectBudget, projectStartDate, projectEndDate } = useProjectBudget(projectId ?? '')

  return (
    <SafeAreaView style={{ flex: 1 }} edges={['top', 'bottom']}>
      <CustomModalHeader title="Add Expense" onClose={() => router.back()} />
      <ExpenseForm
        mode="add"
        projectId={projectId}
        projectBudget={projectBudget}
        existingExpenses={existingExpenses}
        projectStartDate={projectStartDate}
        projectEndDate={projectEndDate}
      />
    </SafeAreaView>
  )
}
