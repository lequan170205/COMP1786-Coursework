package com.expensetracker.admin.data.repository

import com.expensetracker.admin.data.local.dao.ExpenseDao
import com.expensetracker.admin.domain.model.Expense
import com.expensetracker.admin.domain.model.ExpenseMapper.toDomain
import com.expensetracker.admin.domain.model.ExpenseMapper.toEntity
import com.expensetracker.admin.ui.expense.ExpenseFilters
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ExpenseRepository @Inject constructor(
    private val expenseDao: ExpenseDao,
) {

    fun getExpensesForProject(projectId: String): Flow<List<Expense>> =
        expenseDao.getExpensesForProject(projectId).map { list -> list.map { it.toDomain() } }

    fun getExpenseById(expenseId: String): Flow<Expense?> =
        expenseDao.getExpenseByIdFlow(expenseId).map { it?.toDomain() }

    suspend fun getExpenseByIdSync(expenseId: String): Expense? =
        expenseDao.getExpenseById(expenseId)?.toDomain()

    /** Total sum of all expense amounts for a project. */
    fun getTotalExpenseForProject(projectId: String): Flow<Double> =
        expenseDao.getTotalExpenseForProject(projectId).map { it ?: 0.0 }

    fun getPaidExpenseForProject(projectId: String): Flow<Double> =
        expenseDao.getPaidExpenseForProject(projectId).map { it ?: 0.0 }

    fun getPendingExpenseForProject(projectId: String): Flow<Double> =
        expenseDao.getPendingExpenseForProject(projectId).map { it ?: 0.0 }

    fun getExpenseCountForProject(projectId: String): Flow<Int> =
        expenseDao.getExpenseCountForProject(projectId)

    /** Insert a new expense. */
    suspend fun insertExpense(expense: Expense): Result<Unit> = runCatching {
        expenseDao.insert(expense.toEntity())
    }

    /** Update an existing expense. */
    suspend fun updateExpense(expense: Expense): Result<Unit> = runCatching {
        expenseDao.update(expense.toEntity())
    }

    /**
     * Delete an expense by UUID using SOFT-delete semantics.
     *
     * Business rule: never physically delete from local DB during normal UI actions.
     * Mark as deleted + unsynced so the next sync pushes is_deleted=true to Supabase.
     */
    suspend fun deleteExpense(expenseId: String): Result<Unit> = runCatching {
        val now = System.currentTimeMillis()
        expenseDao.softDeleteByIds(listOf(expenseId), now)
    }

    /** Used during sync – fetches all expenses for a project in one shot. */
    suspend fun getExpensesForProjectSync(projectId: String): List<Expense> =
        expenseDao.getExpensesForProjectSync(projectId).map { it.toDomain() }

    /**
     * Global sync query — returns ALL unsynced expenses regardless of their project's
     * sync status. This is the correct fix for the "nested sync" bug.
     */
    suspend fun getAllUnsyncedExpenses(): List<Expense> =
        expenseDao.getAllUnsyncedExpenses().map { it.toDomain() }

    /** Lightweight reactive count — Room re-emits automatically when rows change. */
    fun observeUnsyncedExpenseCount(): Flow<Int> = expenseDao.observeUnsyncedExpenseCount()

    /** Marks an expense as synced in the local database. */
    suspend fun markExpenseAsSynced(expenseId: String, syncedAt: Long) {
        expenseDao.markExpenseAsSynced(expenseId, syncedAt)
    }

    /**
     * Soft-deletes multiple expenses.
     */
    suspend fun softDeleteExpenses(expenseIds: List<String>) {
        expenseDao.softDeleteByIds(expenseIds, System.currentTimeMillis())
    }

    /**
     * Restores previously soft-deleted expenses.
     */
    suspend fun restoreExpenses(expenseIds: List<String>) {
        expenseDao.restoreByIds(expenseIds, System.currentTimeMillis())
    }

    /**
     * Returns soft-deleted expenses that need to be synced to Supabase.
     */
    suspend fun getSoftDeletedExpenses(): List<Expense> =
        expenseDao.getSoftDeletedExpenses().map { it.toDomain() }

    /**
     * ProjectId-scoped advanced expense search.
     * All filter parameters are optional; a null value means "don't constrain this field".
     *
     * @param projectId  Enforces parent-child relationship — only expenses for this project.
     * @param filters    Combined [ExpenseFilters] state from the ViewModel.
     * @param textQuery  Free-text search against claimant and description.
     */
    fun searchExpensesForProject(
        projectId: String,
        filters: ExpenseFilters,
        textQuery: String,
    ): Flow<List<Expense>> =
        expenseDao.searchExpensesForProject(
            projectId  = projectId,
            query      = textQuery.takeIf { it.isNotBlank() },
            status     = filters.paymentStatus?.name,
            startDate  = filters.startDate,
            endDate    = filters.endDate,
            amountMin  = filters.amountMin,
            amountMax  = filters.amountMax,
            sortBy     = filters.sortBy.name,
            sortOrder  = filters.sortOrder.name,
        ).map { entities -> entities.map { it.toDomain() } }
}
