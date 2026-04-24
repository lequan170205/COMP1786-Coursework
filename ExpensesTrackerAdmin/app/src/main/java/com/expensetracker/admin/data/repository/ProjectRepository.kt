package com.expensetracker.admin.data.repository

import com.expensetracker.admin.data.local.dao.ExpenseDao
import com.expensetracker.admin.data.local.dao.ProjectDao
import com.expensetracker.admin.data.local.dao.ProjectWithSpentDao
import com.expensetracker.admin.domain.model.AdvancedFilters
import com.expensetracker.admin.domain.model.Project
import com.expensetracker.admin.domain.model.ProjectMapper.toDomain
import com.expensetracker.admin.domain.model.ProjectMapper.toEntity
import com.expensetracker.admin.domain.model.ProjectWithSpent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProjectRepository @Inject constructor(
    private val projectDao: ProjectDao,
    private val expenseDao: ExpenseDao,
) {

    fun getAllProjects(): Flow<List<Project>> =
        projectDao.getAllProjects().map { list -> list.map { it.toDomain() } }

    /**
     * Returns all projects with their total spent amount pre-joined from the expenses table.
     * Use this for the project list screen to display budget progress bars without extra queries.
     */
    fun getAllProjectsWithSpent(): Flow<List<ProjectWithSpent>> =
        projectDao.getAllProjectsWithSpent().map { list ->
            list.map { dao: ProjectWithSpentDao ->
                ProjectWithSpent(
                    project = dao.project.toDomain(),
                    totalSpentUsd = dao.total_spent ?: 0.0,
                )
            }
        }

    fun getProjectById(projectId: String): Flow<Project?> =
        projectDao.getProjectByIdFlow(projectId).map { it?.toDomain() }

    suspend fun getProjectByIdSync(projectId: String): Project? =
        projectDao.getProjectById(projectId)?.toDomain()

    fun searchProjects(query: String): Flow<List<Project>> =
        projectDao.searchByNameOrDescription(query).map { list -> list.map { it.toDomain() } }

    fun advancedSearch(filters: AdvancedFilters): Flow<List<Project>> =
        projectDao.advancedSearch(
            startDate = filters.startDate,
            endDate = filters.endDate,
            status = filters.status?.name,
            manager = filters.manager,
        ).map { list -> list.map { it.toDomain() } }

    /** Insert a new project. Returns Result.success if the DAO call succeeds. */
    suspend fun insertProject(project: Project): Result<Unit> = runCatching {
        projectDao.insert(project.toEntity())
    }

    /** Update an existing project. */
    suspend fun updateProject(project: Project): Result<Unit> = runCatching {
        projectDao.update(project.toEntity())
    }

    /**
     * Delete a project by UUID using SOFT-delete semantics.
     *
     * Business rule: never physically delete from local DB during normal UI actions.
     * Mark project (and child expenses) as deleted + unsynced so sync can push
     * is_deleted=true to Supabase.
     */
    suspend fun deleteProject(projectId: String): Result<Unit> = runCatching {
        val now = System.currentTimeMillis()
        projectDao.softDeleteByIds(listOf(projectId), now)
        expenseDao.softDeleteByProjectIds(listOf(projectId), now)
    }

    /**
     * Soft-deletes multiple projects and cascades soft-delete to all child expenses.
     * Records the deletion timestamp for sync purposes.
     */
    suspend fun softDeleteProjects(projectIds: List<String>) {
        val now = System.currentTimeMillis()
        projectDao.softDeleteByIds(projectIds, now)
        expenseDao.softDeleteByProjectIds(projectIds, now)
    }

    /**
     * Restores previously soft-deleted projects (and their expenses).
     */
    suspend fun restoreProjects(projectIds: List<String>) {
        val now = System.currentTimeMillis()
        projectDao.restoreByIds(projectIds, now)
        // Restore expenses belonging to these projects
        expenseDao.restoreByProjectIds(projectIds, now)
    }

    /** Returns all projects that have not yet been synced to the cloud. */
    suspend fun getUnsyncedProjects(): List<Project> =
        projectDao.getUnsyncedProjects().map { it.toDomain() }

    /** Returns soft-deleted projects that need to be synced to Supabase. */
    suspend fun getSoftDeletedProjects(): List<Project> =
        projectDao.getSoftDeletedProjects().map { it.toDomain() }

    /** Marks a project as synced. */
    suspend fun markAsSynced(projectId: String, syncedAt: Long) {
        projectDao.markAsSynced(projectId, syncedAt)
    }

    fun getUnsyncedCount(): Flow<Int> = projectDao.getUnsyncedCount()

    fun getTotalCount(): Flow<Int> = projectDao.getTotalCount()

    // ─── Dashboard aggregates ─────────────────────────────────────────
    fun getActiveCount(): Flow<Int> = projectDao.getActiveCount()
    fun getCompletedCount(): Flow<Int> = projectDao.getCompletedCount()
    fun getOnHoldCount(): Flow<Int> = projectDao.getOnHoldCount()
    fun getTotalBudget(): Flow<Double> = projectDao.getTotalBudget()
    fun getTotalSpent(): Flow<Double> = projectDao.getTotalSpent().map { it ?: 0.0 }

    /**
     * HARD-DELETES all projects and expenses from the local Room database.
     * WARNING: This is irreversible. All local data is permanently destroyed.
     * The user MUST confirm via a destructive AlertDialog before calling this.
     * Resets is_synced=false on all records (data will be re-fetched from Supabase on next sync).
     */
    suspend fun resetDatabase() {
        // Delete expenses first (child), then projects (parent) — FK CASCADE is also fine,
        // but explicit ordering is safer and clearer.
        expenseDao.deleteAll()
        projectDao.deleteAll()
    }

    /** Checks whether a projectCode is already in use (excluding a specific projectId for edits). */
    suspend fun isProjectCodeUnique(code: String, excludeProjectId: String? = null): Boolean {
        val project = projectDao.getProjectByCode(code)
        return project == null || project.projectId == excludeProjectId
    }
}
