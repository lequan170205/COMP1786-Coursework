package com.expensetracker.admin.domain.model

/** Detailed sync progress emitted by SyncRepository as a Flow. */
sealed class SyncProgress {
    data class SyncingProject(
        val project: Project,
        val current: Int,
        val total: Int,
    ) : SyncProgress()

    data class SyncingExpense(
        val expense: Expense,
        val current: Int,
        val total: Int,
    ) : SyncProgress()

    data class UploadingReceipt(
        val fileName: String,
        val expenseId: String,
    ) : SyncProgress()

    /**
     * Final success event after a complete sync round-trip.
     *
     * @param pushedProjectCount Projects successfully INSERTed or UPDATEd to Supabase.
     * @param pushedExpenseCount Expenses successfully INSERTed or UPDATEd to Supabase.
     * @param pulledProjectCount Projects INSERTed or UPDATEd from Supabase.
     * @param pulledExpenseCount Expenses INSERTed or UPDATEd from Supabase.
     * @param pushedDeletedProjects Projects SOFT-DELETED on Supabase (is_deleted=true).
     *                              Non-zero indicates deletions were successfully propagated.
     * @param pushedDeletedExpenses Expenses SOFT-DELETED on Supabase (is_deleted=true).
     * @param conflictedExpenseIds IDs of expenses whose push was rejected by Supabase
     *                            due to an OCC version conflict (Server Wins). The
     *                            pull phase has already overwritten these locally.
     */
    data class Success(
        val pushedProjectCount: Int,
        val pushedExpenseCount: Int,
        val pulledProjectCount: Int,
        val pulledExpenseCount: Int,
        val pushedDeletedProjects: Int = 0,
        val pushedDeletedExpenses: Int = 0,
        val conflictedExpenseIds: List<String> = emptyList(),
    ) : SyncProgress()

    data class Error(val message: String) : SyncProgress()
    data object NoNetwork : SyncProgress()

    /**
     * Pulling projects from Supabase (user app → admin app).
     * Projects must be restored locally BEFORE expenses are pulled,
     * because expenses have a foreign-key dependency on projects.
     */
    data class PullingProject(
        val project: Project,
        val current: Int,
        val total: Int,
    ) : SyncProgress()

    /** Pulling expenses from Supabase (user app → admin app). */
    data class PullingExpense(
        val expense: Expense,
        val current: Int,
        val total: Int,
    ) : SyncProgress()

    /** Downloading a receipt image from Supabase Storage. */
    data class PullingReceipt(
        val expenseId: String,
    ) : SyncProgress()

    /**
     * OCC conflict detected during the expense push phase.
     * Emitted after all push operations complete so the UI can react to the full set
     * of conflicts at once rather than one event per conflict.
     *
     * @param conflictedIds Expense IDs whose push was rejected by Supabase
     *                      because the User App had already updated the server row
     *                      (version mismatch). The sync engine HALTS at this point —
     *                      it does NOT proceed to the pull phase. The UI must emit
     *                      SyncState.ConflictDialog to show an explicit resolution dialog.
     */
    data class ConflictDetected(
        val conflictedIds: List<String>,
        val pushedProjectCount: Int,
        val pushedExpenseCount: Int,
    ) : SyncProgress()
}

/** Overall sync state surfaced by SyncViewModel. */
sealed class SyncState {
    data object Idle : SyncState()

    /** @param label The current phase label for the button. @param message Detail text shown in the progress section. @param percent 0–100 overall progress. */
    data class InProgress(
        val label: Label,
        val message: String,
        val percent: Int,
    ) : SyncState() {
        enum class Label {
            PUSHING_PROJECTS,
            PULLING_PROJECTS,
            PUSHING_EXPENSES,
            PUSHING_RECEIPTS,
            PULLING_EXPENSES,
            PULLING_RECEIPTS,
        }
    }

    data class Success(
        val pushedProjectCount: Int,
        val pushedExpenseCount: Int,
        val pulledProjectCount: Int,
        val pulledExpenseCount: Int,
        val pushedDeletedProjects: Int = 0,
        val pushedDeletedExpenses: Int = 0,
        /** IDs of expenses whose local changes were silently discarded because the User App
         *  had already updated the cloud row (version conflict — Server Wins).
         *  A force-pull has been triggered to restore the correct state. */
        val conflictedExpenseIds: List<String> = emptyList(),
    ) : SyncState()

    data class Error(val message: String) : SyncState()

    /**
     * Blocking conflict dialog state. The sync has paused at the end of the Push phase.
     * The UI MUST display an AlertDialog; this state is cleared by the ViewModel
     * once the Admin has chosen a resolution.
     *
     * @param conflictedIds Expense IDs that had OCC version conflicts.
     */
    data class ConflictDialog(
        val conflictedIds: List<String>,
    ) : SyncState()
}

/** Advanced search filter bundle — unified model for both Projects and Expenses search. */
data class AdvancedFilters(
    val startDate: Long? = null,
    val endDate: Long? = null,
    /** Project mode: filter by [ProjectStatus]. Used by [ProjectRepository.advancedSearch]. */
    val status: ProjectStatus? = null,
    /** Project mode: filter by manager name. */
    val manager: String? = null,
    /** Expense mode: minimum USD amount filter. */
    val amountMin: Double? = null,
    /** Expense mode: maximum USD amount filter. */
    val amountMax: Double? = null,
    /** Expense mode: sort dimension. Defaults to DATE. */
    val sortBy: ExpenseSortBy = ExpenseSortBy.DATE,
    /** Expense mode: sort direction. Defaults to DESC. */
    val sortOrder: SortOrder = SortOrder.DESC,
) {
    /** Expense mode: filter by [PaymentStatus]. Separate from [status] to avoid type conflict. */
    var expenseStatus: PaymentStatus? = null

    val isActive: Boolean
        get() = startDate != null || endDate != null || status != null ||
                !manager.isNullOrBlank() || expenseStatus != null ||
                amountMin != null || amountMax != null ||
                sortBy != ExpenseSortBy.DATE || sortOrder != SortOrder.DESC

    /** Returns a copy with all fields reset to defaults. */
    fun cleared() = AdvancedFilters()
}

/** Sort dimension for expense search results. */
enum class ExpenseSortBy { DATE, AMOUNT }

/** Sort direction for expense search results. */
enum class SortOrder { ASC, DESC }
