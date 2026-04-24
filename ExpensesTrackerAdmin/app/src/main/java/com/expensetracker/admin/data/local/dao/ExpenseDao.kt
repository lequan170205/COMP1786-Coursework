package com.expensetracker.admin.data.local.dao

import androidx.room.*
import com.expensetracker.admin.data.local.entity.ExpenseEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ExpenseDao {

    // ─── Insert ───────────────────────────────────────────────────────
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(expense: ExpenseEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(expenses: List<ExpenseEntity>)

    // ─── Update ──────────────────────────────────────────────────────
    @Update
    suspend fun update(expense: ExpenseEntity)

    // ─── Delete ──────────────────────────────────────────────────────
    @Delete
    suspend fun delete(expense: ExpenseEntity)

    @Query("DELETE FROM expenses WHERE id = :expenseId")
    suspend fun deleteById(expenseId: String)

    // ─── Soft Delete ─────────────────────────────────────────────────
    /**
     * Batch soft-delete: marks multiple expenses as deleted and records the deletion time.
     */
    @Query("""
        UPDATE expenses
        SET is_deleted = 1,
            deleted_at = :deletedAt,
            updated_at = :deletedAt,
            is_synced = 0
        WHERE id IN (:ids)
    """)
    suspend fun softDeleteByIds(ids: List<String>, deletedAt: Long)

    /**
     * Restore previously soft-deleted expenses.
     */
    @Query("""
        UPDATE expenses
        SET is_deleted = 0,
            deleted_at = NULL,
            updated_at = :restoredAt,
            is_synced = 0
        WHERE id IN (:ids)
    """)
    suspend fun restoreByIds(ids: List<String>, restoredAt: Long)

    /**
     * Restore expenses belonging to given projects (used when restoring projects).
     */
    @Query("""
        UPDATE expenses
        SET is_deleted = 0,
            deleted_at = NULL,
            updated_at = :restoredAt,
            is_synced = 0
        WHERE project_id IN (:projectIds)
    """)
    suspend fun restoreByProjectIds(projectIds: List<String>, restoredAt: Long)

    /**
     * Cascade soft-delete: marks all expenses belonging to given projects as deleted.
     * Called when a project is soft-deleted.
     */
    @Query("""
        UPDATE expenses
        SET is_deleted = 1,
            deleted_at = :deletedAt,
            updated_at = :deletedAt,
            is_synced = 0
        WHERE project_id IN (:projectIds)
    """)
    suspend fun softDeleteByProjectIds(projectIds: List<String>, deletedAt: Long)

    // ─── Query – All for a specific project (excludes soft-deleted) ──
    @Query("SELECT * FROM expenses WHERE project_id = :projectId AND is_deleted = 0 ORDER BY date_of_expense DESC")
    fun getExpensesForProject(projectId: String): Flow<List<ExpenseEntity>>

    // ─── Query – Single ───────────────────────────────────────────────
    @Query("SELECT * FROM expenses WHERE id = :expenseId")
    suspend fun getExpenseById(expenseId: String): ExpenseEntity?

    @Query("SELECT * FROM expenses WHERE id = :expenseId")
    fun getExpenseByIdFlow(expenseId: String): Flow<ExpenseEntity?>

    // ─── Aggregation (excludes soft-deleted) ──────────────────────────
    @Query("SELECT SUM(amount_usd) FROM expenses WHERE project_id = :projectId AND is_deleted = 0")
    fun getTotalExpenseForProject(projectId: String): Flow<Double?>

    @Query("SELECT COUNT(*) FROM expenses WHERE project_id = :projectId AND is_deleted = 0")
    fun getExpenseCountForProject(projectId: String): Flow<Int>

    // ─── Sync helpers ─────────────────────────────────────────────────
    @Query("SELECT * FROM expenses WHERE project_id = :projectId AND is_synced = 0 AND is_deleted = 0")
    suspend fun getExpensesForProjectSync(projectId: String): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE is_synced = 0 AND is_deleted = 0")
    suspend fun getAllUnsyncedExpenses(): List<ExpenseEntity>

    @Query("SELECT COUNT(*) FROM expenses WHERE is_synced = 0 AND is_deleted = 0")
    fun observeUnsyncedExpenseCount(): Flow<Int>

    @Query("DELETE FROM expenses WHERE project_id = :projectId")
    suspend fun deleteAllForProject(projectId: String)

    @Query("UPDATE expenses SET is_synced = 1, last_synced_at = :syncedAt WHERE id = :expenseId")
    suspend fun markExpenseAsSynced(expenseId: String, syncedAt: Long)

    /**
     * Returns soft-deleted expenses that have not yet been synced to Supabase.
     */
    @Query("SELECT * FROM expenses WHERE is_deleted = 1 AND (last_synced_at IS NULL OR deleted_at > last_synced_at)")
    suspend fun getSoftDeletedExpenses(): List<ExpenseEntity>

    /**
     * Batch marks multiple expenses as synced.
     *
     * CRITICAL USE CASE — conflict resolution (accept server version):
     * After the Admin accepts the server state, conflicted rows have isSynced=false
     * from the original OCC conflict. If we don't reset isSynced=true before pulling,
     * pullExpensesFromSupabase's pending-edit guard skips those rows entirely,
     * leaving the stale conflicted record in Room → same conflict on next sync.
     *
     * Setting lastSyncedAt=0L guarantees cloud.updated_at (always ≥ 1ms) will compare
     * as strictly newer (cloudMs > 0), so the pull correctly overwrites the local row.
     *
     * @param expenseIds The expense IDs to mark as synced.
     * @param syncedAt   Use 0L here during conflict resolution. For normal post-push
     *                   marking, use System.currentTimeMillis().
     */
    @Query("""
        UPDATE expenses
        SET is_synced = 1,
            last_synced_at = :syncedAt
        WHERE id IN (:expenseIds)
    """)
    suspend fun markSynced(expenseIds: List<String>, syncedAt: Long)

    /**
     * Soft-delete a single expense locally (inbound from Supabase pull).
     * Used when the Sync Engine pulls a remote row with is_deleted=true.
     * Marks is_deleted=1, sets deleted_at / updated_at to the cloud's deletion timestamp,
     * and resets is_synced=0 so the Admin's local deletion state is re-pushed if needed.
     */
    @Query("""
        UPDATE expenses
        SET is_deleted = 1,
            deleted_at = :deletedAt,
            updated_at = :deletedAt,
            is_synced = 0
        WHERE id = :expenseId
    """)
    suspend fun softDeleteExpense(expenseId: String, deletedAt: Long)

    /**
     * Updates the local version and sync metadata after a successful push to Supabase.
     * Called when Supabase confirms the upsert matched the OCC version filter.
     * Writes back the incremented version returned by Supabase so subsequent pushes
     * use the correct (cloud) version as their filter.
     *
     * @param expenseId  The expense whose version to update.
     * @param version    The incremented version that Supabase returned.
     * @param syncedAt   The sync timestamp (System.currentTimeMillis() at push time).
     */
    @Query("""
        UPDATE expenses
        SET is_synced = 1,
            last_synced_at = :syncedAt,
            version = :version
        WHERE id = :expenseId
    """)
    suspend fun updateVersionAfterPush(expenseId: String, version: Long, syncedAt: Long)

    /**
     * Updates only the cached receipt storage path after a successful upload.
     * This avoids clobbering sync metadata such as is_synced / last_synced_at / version.
     */
    @Query("""
        UPDATE expenses
        SET receipt_image_path = :receiptPath
        WHERE id = :expenseId
    """)
    suspend fun updateReceiptPath(expenseId: String, receiptPath: String?)

    /**
     * HARD-DELETES every row from the expenses table.
     * Used by the "Reset Database" feature in Feature B.
     * WARNING: This bypasses soft-delete — use only when the user has explicitly
     * confirmed the destructive action via AlertDialog.
     */
    @Query("DELETE FROM expenses")
    suspend fun deleteAll()

    /**
     * Returns total paid amount (USD) for a project.
     */
    @Query("SELECT SUM(amount_usd) FROM expenses WHERE project_id = :projectId AND is_deleted = 0 AND payment_status = 'PAID'")
    fun getPaidExpenseForProject(projectId: String): Flow<Double?>

    /**
     * Returns total pending amount (USD) for a project.
     */
    @Query("SELECT SUM(amount_usd) FROM expenses WHERE project_id = :projectId AND is_deleted = 0 AND payment_status = 'PENDING'")
    fun getPendingExpenseForProject(projectId: String): Flow<Double?>

    /**
     * ProjectId-scoped expense search supporting all filter dimensions.
     * Enforces projectId so expenses are never shown outside their parent project.
     *
     * @param projectId  Restricts results to this project only (parent-child enforcement).
     * @param query     Free-text. Matches claimant OR description (case-insensitive).
     * @param status    Exact match on payment_status (e.g. "PENDING", "APPROVED").
     * @param startDate Epoch ms — date_of_expense >= startDate (inclusive).
     * @param endDate   Epoch ms — date_of_expense <= endDate (inclusive).
     * @param amountMin Filter: COALESCE(amount_usd, amount) >= amountMin. Pass null to skip.
     * @param amountMax Filter: COALESCE(amount_usd, amount) <= amountMax. Pass null to skip.
     * @param sortBy    "DATE" or "AMOUNT".
     * @param sortOrder "ASC" or "DESC".
     */
    @Query("""
        SELECT * FROM expenses
        WHERE project_id = :projectId
          AND is_deleted = 0
          AND (:query IS NULL OR :query = ''
               OR LOWER(claimant) LIKE '%' || LOWER(:query) || '%'
               OR LOWER(description) LIKE '%' || LOWER(:query) || '%')
          AND (:status IS NULL OR payment_status = :status)
          AND (:startDate IS NULL OR date_of_expense >= :startDate)
          AND (:endDate   IS NULL OR date_of_expense <= :endDate)
          AND (:amountMin IS NULL OR COALESCE(amount_usd, amount) >= :amountMin)
          AND (:amountMax IS NULL OR COALESCE(amount_usd, amount) <= :amountMax)
        ORDER BY
            CASE WHEN :sortBy = 'DATE'  AND :sortOrder = 'ASC' THEN date_of_expense END ASC,
            CASE WHEN :sortBy = 'DATE'  AND :sortOrder = 'DESC' THEN date_of_expense END DESC,
            CASE WHEN :sortBy = 'AMOUNT' AND :sortOrder = 'ASC' THEN COALESCE(amount_usd, amount) END ASC,
            CASE WHEN :sortBy = 'AMOUNT' AND :sortOrder = 'DESC' THEN COALESCE(amount_usd, amount) END DESC
    """)
    fun searchExpensesForProject(
        projectId: String,
        query: String?,
        status: String?,
        startDate: Long?,
        endDate: Long?,
        amountMin: Double?,
        amountMax: Double?,
        sortBy: String,
        sortOrder: String,
    ): Flow<List<ExpenseEntity>>
}
