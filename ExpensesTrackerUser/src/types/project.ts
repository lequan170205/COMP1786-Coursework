export interface Project {
  id: string
  project_code: string
  project_name: string
  project_description: string
  start_date: number // Unix timestamp ms
  end_date: number | null
  project_manager: string
  project_status: string
  project_budget: number
  created_at: number
  updated_at: number
  special_requirements: string | null
  client_department: string | null
}
