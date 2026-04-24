package com.expensetracker.admin.data.local.dao

import androidx.room.*
import com.expensetracker.admin.data.local.entity.ProjectEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {

    // ─── Insert ───────────────────────────────────────────────────────
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(project: ProjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(projects: List<ProjectEntity>)

    // ─── Update ──────────────────────────────────────────────────────
    @Update
    suspend fun update(project: ProjectEntity)

    // ─── Delete ──────────────────────────────────────────────────────
    @Delete
    suspend fun delete(project: ProjectEntity)

    @Query("DELETE FROM projects WHERE project_id = :projectId")
    suspend fun deleteById(projectId: String)

    // ─── Soft Delete ─────────────────────────────────────────────────
    /**
     * Batch soft-delete: marks multiple projects as deleted and records the deletion time.
     * Also cascades soft-delete to all child expenses via softDeleteByProjectIds.
     */
    @Query("""
        UPDATE projects
        SET is_deleted = 1,
            deleted_at = :deletedAt,
            updated_at = :deletedAt,
            is_synced = 0
        WHERE project_id IN (:ids)
    """)
    suspend fun softDeleteByIds(ids: List<String>, deletedAt: Long)

    /**
     * Restore previously soft-deleted projects.
     */
    @Query("""
        UPDATE projects
        SET is_deleted = 0,
            deleted_at = NULL,
            updated_at = :restoredAt,
            is_synced = 0
        WHERE project_id IN (:ids)
    """)
    suspend fun restoreByIds(ids: List<String>, restoredAt: Long)

    // ─── Query – All (excludes soft-deleted) ────────────────────────
    @Query("SELECT * FROM projects WHERE is_deleted = 0 ORDER BY start_date DESC")
    fun getAllProjects(): Flow<List<ProjectEntity>>

    // ─── Query – Single ──────────────────────────────────────────────
    @Query("SELECT * FROM projects WHERE project_id = :projectId")
    suspend fun getProjectById(projectId: String): ProjectEntity?

    @Query("SELECT * FROM projects WHERE project_id = :projectId")
    fun getProjectByIdFlow(projectId: String): Flow<ProjectEntity?>

    // ─── Search (excludes soft-deleted) ─────────────────────────────
    @Query("""
        SELECT * FROM projects
        WHERE is_deleted = 0
          AND (project_name LIKE '%' || :query || '%'
               OR project_description LIKE '%' || :query || '%')
        ORDER BY start_date DESC
    """)
    fun searchByNameOrDescription(query: String): Flow<List<ProjectEntity>>

    @Query("""
        SELECT * FROM projects
        WHERE is_deleted = 0
          AND (:startDate IS NULL OR start_date >= :startDate)
          AND (:endDate IS NULL OR end_date <= :endDate)
          AND (:status IS NULL OR project_status = :status)
          AND (:manager IS NULL OR project_manager LIKE '%' || :manager || '%')
        ORDER BY start_date DESC
    """)
    fun advancedSearch(
        startDate: Long?,
        endDate: Long?,
        status: String?,
        manager: String?,
    ): Flow<List<ProjectEntity>>

    // ─── Project with spent (for list cards) ──────────────────────────
    /**
     * Returns all projects with their total spent amount joined in.
     * COALESCE(amount_usd, amount) counts non-USD expenses by original amount
     * when FX conversion (amount_usd) is null.
     */
    @Query("""
        SELECT p.*, COALESCE(SUM(e.amount_usd), SUM(e.amount)) AS total_spent
        FROM projects p
        LEFT JOIN expenses e ON p.project_id = e.project_id AND e.is_deleted = 0
        WHERE p.is_deleted = 0
        GROUP BY p.project_id
        ORDER BY p.start_date DESC
    """)
    fun getAllProjectsWithSpent(): Flow<List<ProjectWithSpentDao>>

    // ─── Sync helpers ─────────────────────────────────────────────────
    @Query("SELECT * FROM projects WHERE is_synced = 0 AND is_deleted = 0")
    suspend fun getUnsyncedProjects(): List<ProjectEntity>

    @Query("UPDATE projects SET is_synced = 1, last_synced_at = :syncedAt WHERE project_id = :projectId")
    suspend fun markAsSynced(projectId: String, syncedAt: Long)

    @Query("SELECT COUNT(*) FROM projects WHERE is_synced = 0 AND is_deleted = 0")
    fun getUnsyncedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM projects WHERE is_deleted = 0")
    fun getTotalCount(): Flow<Int>

    // ─── Dashboard aggregates ───────────────────────────────────────────
    @Query("SELECT COUNT(*) FROM projects WHERE is_deleted = 0 AND project_status = 'ACTIVE'")
    fun getActiveCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM projects WHERE is_deleted = 0 AND project_status = 'COMPLETED'")
    fun getCompletedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM projects WHERE is_deleted = 0 AND project_status = 'ON_HOLD'")
    fun getOnHoldCount(): Flow<Int>

    /**
     * Total budget across all non-deleted projects.
     */
    @Query("SELECT COALESCE(SUM(project_budget), 0) FROM projects WHERE is_deleted = 0")
    fun getTotalBudget(): Flow<Double>

    /**
     * Total spent across all non-deleted expenses (across all projects).
     */
    @Query("SELECT COALESCE(SUM(e.amount_usd), SUM(e.amount)) FROM expenses e WHERE e.is_deleted = 0")
    fun getTotalSpent(): Flow<Double?>

    @Query("SELECT * FROM projects WHERE project_code = :code LIMIT 1")
    suspend fun getProjectByCode(code: String): ProjectEntity?

    /**
     * Returns soft-deleted projects that have not yet been synced to Supabase.
     * These need to be pushed with is_deleted=true so the user app sees them as gone.
     */
    @Query("SELECT * FROM projects WHERE is_deleted = 1 AND (last_synced_at IS NULL OR deleted_at > last_synced_at)")
    suspend fun getSoftDeletedProjects(): List<ProjectEntity>

    /**
     * Batch marks multiple projects as synced.
     *
     * CRITICAL USE CASE — conflict resolution (accept server version):
     * After the Admin accepts the server state, conflicted rows have isSynced=false
     * from the original OCC conflict. Setting lastSyncedAt=0L guarantees
     * cloud.updated_at will compare as strictly newer so the pull overwrites correctly.
     */
    @Query("""
        UPDATE projects
        SET is_synced = 1,
            last_synced_at = :syncedAt
        WHERE project_id IN (:projectIds)
    """)
    suspend fun markSynced(projectIds: List<String>, syncedAt: Long)

    /**
     * Soft-delete a single project locally (inbound from Supabase pull).
     * Used when the Sync Engine pulls a remote row with is_deleted=true.
     * Marks is_deleted=1, sets deleted_at / updated_at to the cloud's deletion timestamp,
     * and resets is_synced=0 so the Admin's local deletion state is re-pushed if needed.
     */
    @Query("""
        UPDATE projects
        SET is_deleted = 1,
            deleted_at = :deletedAt,
            updated_at = :deletedAt,
            is_synced = 0
        WHERE project_id = :projectId
    """)
    suspend fun softDeleteProject(projectId: String, deletedAt: Long)

    /**
     * HARD-DELETES every row from the projects table.
     * Used by the "Reset Database" feature in Feature B.
     * WARNING: This bypasses soft-delete — use only when the user has explicitly
     * confirmed the destructive action via AlertDialog.
     */
    @Query("DELETE FROM projects")
    suspend fun deleteAll()
}
