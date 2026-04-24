import { useState, useEffect } from 'react'
import { supabase } from '../lib/supabase'

export function useProjectBudget(projectId: string) {
  const [projectBudget, setProjectBudget]     = useState(0)
  const [projectStartDate, setProjectStartDate] = useState<number | null>(null)
  const [projectEndDate, setProjectEndDate]   = useState<number | null>(null)
  const [loading, setLoading]                = useState(true)

  useEffect(() => {
    if (!projectId) return
    setLoading(true)
    supabase
      .from('projects')
      .select('project_budget, start_date, end_date')
      .eq('id', projectId)
      .eq('is_deleted', false)
      .single()
      .then(({ data }) => {
        setProjectBudget(data?.project_budget ?? 0)
        setProjectStartDate(data?.start_date ?? null)
        setProjectEndDate(data?.end_date ?? null)
        setLoading(false)
      })
  }, [projectId])

  return { projectBudget, projectStartDate, projectEndDate }
}
